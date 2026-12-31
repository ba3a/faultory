package com.faultory.core.shop

import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.BinaryUpgradeTree
import com.faultory.core.content.FaultyProductStrategy
import com.faultory.core.content.MachineRecipe
import com.faultory.core.content.MachineShapeTile
import com.faultory.core.content.MachineSlotSpec
import com.faultory.core.content.MachineSlotType
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.QaMachineProfile
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.content.WorkerRoleProfile
import com.faultory.core.encounters.CashEarnedEvent
import com.faultory.core.encounters.CashFlowReason
import com.faultory.core.encounters.EventBus
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.ObjectPlacedEvent
import com.faultory.core.encounters.ObjectSoldEvent
import com.faultory.core.encounters.ProductDestroyedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.shop.systems.WorkerReplanState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShopFloorSellTest {

    private val published = mutableListOf<GameEvent>()

    @Test
    fun `a sale refunds the price in full during prep and half of it, rounded down, after`() {
        val shopFloor = floor(cash = 500)
        val first = buy(shopFloor, PlacedShopObjectKind.WORKER, WORKER, TileCoordinate(2, 6))
        val second = buy(shopFloor, PlacedShopObjectKind.WORKER, WORKER, TileCoordinate(3, 6))

        assertEquals(85, first.investedCash)
        assertEquals(85, shopFloor.saleQuote(first.id, isShiftStarted = false))
        assertEquals(85, shopFloor.sell(first.id, isShiftStarted = false))
        assertEquals(42, shopFloor.sell(second.id, isShiftStarted = true))
        assertEquals(500 - 85 - 85 + 85 + 42, shopFloor.cash)
        assertNull(shopFloor.findObjectById(first.id))
    }

    @Test
    fun `the authored share sets the refund after the start only, rounded down from its decimal value`() {
        val shopFloor = floor(cash = 500, shiftRefundShare = 0.7f)
        val worker = buy(shopFloor, PlacedShopObjectKind.WORKER, WORKER, TileCoordinate(2, 6))

        assertEquals(85, shopFloor.saleQuote(worker.id, isShiftStarted = false))
        // 59.5 rounds down.
        assertEquals(59, shopFloor.saleQuote(worker.id, isShiftStarted = true))
    }

    @Test
    fun `a whole refund does not lose a coin to the float product`() {
        val machine = PlacedShopObject.Machine("machine-1", BENCH, TileCoordinate(2, 6), investedCash = 100)
        val shopFloor = floor(ShopFloorSnapshot(placements = listOf(machine)), shiftRefundShare = 0.7f)

        assertEquals(70, shopFloor.saleQuote("machine-1", isShiftStarted = true))
    }

    @Test
    fun `upgrades count as invested money and survive a save`() {
        val shopFloor = floor(cash = 500)
        val machine = buy(shopFloor, PlacedShopObjectKind.MACHINE, BENCH, TileCoordinate(2, 6))
        assertTrue(shopFloor.tryUpgradeObject(machine.id, PRESS, cost = 70))

        val saved = FaultoryJson.instance.encodeToString(ShopFloorSnapshot.serializer(), shopFloor.snapshot())
        val reloaded = floor(
            snapshot = FaultoryJson.instance.decodeFromString(ShopFloorSnapshot.serializer(), saved)
        )

        assertEquals(120, reloaded.saleQuote(machine.id, isShiftStarted = false))
        assertEquals(60, reloaded.sell(machine.id, isShiftStarted = true))
    }

    @Test
    fun `a sale publishes the object sold and the cash earned with their counters`() {
        val shopFloor = floor(cash = 500)
        val worker = buy(shopFloor, PlacedShopObjectKind.WORKER, WORKER, TileCoordinate(2, 6))

        shopFloor.sell(worker.id, isShiftStarted = false)

        val bought = published.filterIsInstance<ObjectPlacedEvent>().single()
        val sold = published.filterIsInstance<ObjectSoldEvent>().single()
        assertEquals(-85, bought.cashChange)
        assertEquals(TileCoordinate(2, 6), sold.tile)
        assertEquals(worker.id, sold.objectId)
        assertEquals(85, sold.refund)
        val keys = sold.counterKeys("level")
        assertTrue("object.sold.__all__" in keys)
        assertTrue("object.sold.level.kind.worker" in keys)
        assertTrue("object.sold.level.catalog.$WORKER" in keys)
        val earned = published.filterIsInstance<CashEarnedEvent>().single()
        assertEquals(CashFlowReason.SALE, earned.reason)
        assertTrue("cash.earned.level.reason.sale" in earned.counterKeys("level"))
    }

    @Test
    fun `a spawned unit cannot be sold`() {
        val cleaner = worker("worker-1", TileCoordinate(2, 6)).copy(
            workerRole = WorkerRole.CLEANER,
            isSpawned = true
        )
        val shopFloor = floor(ShopFloorSnapshot(placements = listOf(cleaner)))

        assertNull(shopFloor.saleQuote("worker-1", isShiftStarted = false))
        assertNull(shopFloor.sell("worker-1", isShiftStarted = false))
        assertNotNull(shopFloor.findObjectById("worker-1"))
    }

    @Test
    fun `a carried product goes to the floor at the worker's tile`() {
        val shopFloor = floor(
            ShopFloorSnapshot(
                placements = listOf(worker("worker-1", TileCoordinate(2, 6)).copy(carriedProductId = "product-1")),
                products = listOf(carried("product-1", "worker-1", ProductFaultReason.SABOTAGE))
            )
        )

        shopFloor.sell("worker-1", isShiftStarted = false)

        val product = shopFloor.activeProducts.single()
        assertEquals(ShopProductState.ON_FLOOR, product.state)
        assertEquals(TileCoordinate(2, 6), product.tile)
        assertNull(product.holderObjectId)
        assertNull(product.carrierWorkerId)
        assertEquals(ProductFaultReason.SABOTAGE, product.faultReason)
    }

    @Test
    fun `a carried product goes onto the belt under the worker`() {
        val beltTile = TileCoordinate(10, BELT_Y)
        val shopFloor = floor(
            ShopFloorSnapshot(
                placements = listOf(worker("worker-1", beltTile).copy(carriedProductId = "product-1")),
                products = listOf(carried("product-1", "worker-1"))
            )
        )

        shopFloor.sell("worker-1", isShiftStarted = false)

        assertEquals(ShopProductState.ON_BELT, shopFloor.activeProducts.single().state)
        assertEquals(beltTile, shopFloor.activeProducts.single().tile)
    }

    @Test
    fun `a sold machine leaves its finished, buffered and stored products on free floor tiles`() {
        val machineTile = TileCoordinate(5, 5)
        val shopFloor = floor(
            ShopFloorSnapshot(
                placements = listOf(
                    PlacedShopObject.Machine(
                        id = "machine-1",
                        catalogId = PRESS,
                        position = machineTile,
                        faultyInventoryCount = 2
                    )
                ),
                machineRecipeStates = listOf(
                    MachineRecipeState(
                        machineId = "machine-1",
                        inputBuffer = mutableMapOf("steel" to 3),
                        outputQueue = mutableListOf(
                            QueuedMachineOutput("product-1", "wheel", ProductFaultReason.SABOTAGE)
                        ),
                        inputFaults = mutableMapOf("steel" to mutableListOf(ProductFaultReason.PRODUCTION_DEFECT))
                    )
                )
            )
        )

        shopFloor.sell("machine-1", isShiftStarted = false)

        val products = shopFloor.activeProducts
        assertEquals(6, products.size)
        assertEquals(6, products.map { it.tile }.toSet().size)
        assertTrue(products.all { it.state == ShopProductState.ON_FLOOR && it.tile!!.y != BELT_Y })
        assertTrue(products.all { it.tile!!.manhattanDistanceTo(machineTile) <= 2 })
        assertEquals(ProductFaultReason.SABOTAGE, products.single { it.id == "product-1" }.faultReason)
        val steel = products.filter { it.productId == "steel" }
        assertEquals(3, steel.size)
        assertEquals(listOf(ProductFaultReason.PRODUCTION_DEFECT), steel.mapNotNull { it.faultReason })
        val stored = products.filter { it.productId == "wheel" && it.id != "product-1" }
        assertEquals(List(2) { ProductFaultReason.PRODUCTION_DEFECT }, stored.map { it.faultReason })
        assertTrue(shopFloor.machineRecipeStates.isEmpty())
    }

    @Test
    fun `selling a machine in production cancels only the unfinished batch`() {
        val shopFloor = floor(cash = 500)
        val machine = buy(shopFloor, PlacedShopObjectKind.MACHINE, PRESS, TileCoordinate(5, 5))
        shopFloor.update(0.1f, emptyMap())
        assertEquals(1, shopFloor.machineProductionStates.size)

        shopFloor.sell(machine.id, isShiftStarted = false)

        assertTrue(shopFloor.machineProductionStates.isEmpty())
        assertTrue(shopFloor.activeProducts.isEmpty())
    }

    @Test
    fun `products that do not fit on a full floor are destroyed with an event`() {
        val shopFloor = floor(
            ShopFloorSnapshot(
                placements = listOf(PlacedShopObject.Machine("machine-1", PRESS, TileCoordinate(0, 0))),
                machineRecipeStates = listOf(
                    MachineRecipeState(machineId = "machine-1", inputBuffer = mutableMapOf("steel" to 3))
                )
            ),
            // One floor tile beside the belt row: the machine's own.
            floorRect = TileRect(x = 0, y = 0, width = 1, height = 1),
            belts = emptyList()
        )

        shopFloor.sell("machine-1", isShiftStarted = false)

        assertEquals(1, shopFloor.activeProducts.size)
        assertEquals(2, published.filterIsInstance<ProductDestroyedEvent>().size)
    }

    @Test
    fun `selling during a machine inspection leaves the product where it is, to be inspected again`() {
        val beltTile = TileCoordinate(9, BELT_Y)
        val gate = PlacedShopObject.Machine("machine-1", GATE, TileCoordinate(9, BELT_Y - 1))
        val shopFloor = floor(
            ShopFloorSnapshot(
                placements = listOf(gate),
                products = listOf(carried("product-1", "machine-1").copy(carrierWorkerId = null)),
                qaInspectionStates = listOf(QaInspectionState("machine-1", "product-1", beltTile))
            )
        )

        shopFloor.sell("machine-1", isShiftStarted = false)

        val product = shopFloor.activeProducts.single()
        assertEquals(ShopProductState.ON_BELT, product.state)
        assertEquals(beltTile, product.tile)
        assertNull(product.holderObjectId)
        assertTrue(product.inspectedByObjectIds.isEmpty())
        assertTrue(shopFloor.qaInspectionStates.isEmpty())
        assertTrue(!shopFloor.isUnderInspection("product-1"))
    }

    @Test
    fun `selling an inspecting worker puts the product back on the belt`() {
        val beltTile = TileCoordinate(9, BELT_Y)
        val post = TileCoordinate(9, BELT_Y - 1)
        val shopFloor = floor(
            ShopFloorSnapshot(
                placements = listOf(
                    worker("worker-1", post).copy(
                        workerRole = WorkerRole.QA,
                        qaPostTile = post,
                        carriedProductId = "product-1"
                    )
                ),
                products = listOf(
                    carried("product-1", "worker-1").copy(inspectedByObjectIds = setOf("worker-1"))
                ),
                qaInspectionStates = listOf(QaInspectionState("worker-1", "product-1", beltTile))
            )
        )

        shopFloor.sell("worker-1", isShiftStarted = false)

        assertEquals(beltTile, shopFloor.activeProducts.single().tile)
        assertEquals(ShopProductState.ON_BELT, shopFloor.activeProducts.single().state)
        assertTrue(shopFloor.activeProducts.single().inspectedByObjectIds.isEmpty())
        assertTrue(shopFloor.qaInspectionStates.isEmpty())
    }

    @Test
    fun `an inspected product stays on the belt when another has moved into its tile`() {
        val beltTile = TileCoordinate(9, BELT_Y)
        val post = TileCoordinate(9, BELT_Y - 1)
        val inspectors = listOf(
            PlacedShopObject.Machine("inspector-1", GATE, post),
            worker("inspector-1", post).copy(
                workerRole = WorkerRole.QA,
                qaPostTile = post,
                carriedProductId = "product-1"
            )
        )
        for (inspector in inspectors) {
            val next = ShopProduct("product-2", "wheel", "supply", null, ShopProductState.ON_BELT, tile = beltTile)
            val shopFloor = floor(
                ShopFloorSnapshot(
                    placements = listOf(inspector),
                    products = listOf(carried("product-1", "inspector-1"), next),
                    qaInspectionStates = listOf(QaInspectionState("inspector-1", "product-1", beltTile))
                )
            )

            shopFloor.sell("inspector-1", isShiftStarted = false)

            val inspected = shopFloor.activeProducts.single { it.id == "product-1" }
            assertEquals(ShopProductState.ON_BELT, inspected.state)
            assertEquals(1, inspected.tile!!.manhattanDistanceTo(beltTile))
            assertEquals(BELT_Y, inspected.tile!!.y)
        }
    }

    @Test
    fun `workers of a sold machine are idle and can be reassigned`() {
        val shopFloor = floor(cash = 500)
        val first = buy(shopFloor, PlacedShopObjectKind.MACHINE, BENCH, TileCoordinate(2, 6))
        val second = buy(shopFloor, PlacedShopObjectKind.MACHINE, BENCH, TileCoordinate(6, 6))
        val worker = buy(shopFloor, PlacedShopObjectKind.WORKER, WORKER, TileCoordinate(4, 9))
        shopFloor.assignWorkerToMachine(worker.id, first.id, workers).assertSuccess()
        shopFloor.state.updateReplanState(worker.id) {
            WorkerReplanState(cooldownRemainingSeconds = 1f, cooldownTargetId = first.id)
        }

        shopFloor.sell(first.id, isShiftStarted = false)

        val idle = shopFloor.findObjectById(worker.id) as PlacedShopObject.Worker
        assertNull(idle.assignedMachineId)
        assertNull(idle.assignedSlotIndex)
        assertTrue(idle.movementPath.isEmpty())
        assertEquals(WorkerReplanState(), shopFloor.state.replanStateFor(worker.id))
        assertNull(shopFloor.state.operatorWorkerForMachine(first.id))
        assertIndexesAgreeWithRebuild(shopFloor)
        shopFloor.assignWorkerToMachine(worker.id, second.id, workers).assertSuccess()
    }

    @Test
    fun `selling clears pursuits, rework targets and interactions that point at the unit`() {
        val saboteur = worker("worker-1", TileCoordinate(2, 6))
        val guard = worker("worker-2", TileCoordinate(5, 6)).copy(
            workerRole = WorkerRole.SECURITY,
            pursuitTargetWorkerId = "worker-1",
            movementPath = listOf(TileCoordinate(4, 6))
        )
        val carrier = worker("worker-3", TileCoordinate(2, 7)).copy(carriedProductId = "product-1")
        val shopFloor = floor(
            ShopFloorSnapshot(
                placements = listOf(saboteur, guard, carrier),
                products = listOf(carried("product-1", "worker-3").copy(reworkTargetMachineId = "worker-1")),
                workerAnimationStates = mapOf(
                    "worker-1" to WorkerAnimationState(interaction = interaction("worker-3")),
                    "worker-3" to WorkerAnimationState(interaction = interaction("worker-1"))
                )
            )
        )

        shopFloor.sell("worker-1", isShiftStarted = false)

        val freed = shopFloor.findObjectById("worker-2") as PlacedShopObject.Worker
        assertNull(freed.pursuitTargetWorkerId)
        assertTrue(freed.movementPath.isEmpty())
        assertNull(shopFloor.workerAnimationState("worker-3").interaction)
        assertNull(shopFloor.activeProducts.single().reworkTargetMachineId)
        assertIndexesAgreeWithRebuild(shopFloor)
    }

    private fun interaction(partnerId: String) = ActiveInteraction(
        definitionId = "hand-off",
        partnerObjectId = partnerId,
        role = InteractionRole.RECIPIENT,
        durationSeconds = 1f
    )

    private fun assertIndexesAgreeWithRebuild(shopFloor: ShopFloor) {
        val live = shopFloor.state.secondaryIndexSnapshot()
        shopFloor.state.rebuildSecondaryIndicesFromScratch()
        assertEquals(shopFloor.state.secondaryIndexSnapshot(), live)
    }

    private fun WorkerAssignmentResult.assertSuccess() =
        assertTrue(this is WorkerAssignmentResult.Success, "assignment failed: $this")

    private fun buy(
        shopFloor: ShopFloor,
        kind: PlacedShopObjectKind,
        catalogId: String,
        tile: TileCoordinate
    ): PlacedShopObject {
        val result = shopFloor.purchaseAndPlace(kind, catalogId, tile, workers)
        assertTrue(result is PurchaseResult.Success, "purchase failed: $result")
        return result.placedObject
    }

    private fun worker(id: String, tile: TileCoordinate) =
        PlacedShopObject.Worker(id = id, catalogId = WORKER, position = tile)

    private fun carried(id: String, holderId: String, faultReason: ProductFaultReason? = null) = ShopProduct(
        id = id,
        productId = "wheel",
        sourceMachineId = "supply",
        faultReason = faultReason,
        state = ShopProductState.CARRIED,
        carrierWorkerId = holderId,
        holderObjectId = holderId
    )

    private fun floor(
        snapshot: ShopFloorSnapshot = ShopFloorSnapshot(),
        cash: Int = snapshot.cash,
        floorRect: TileRect? = null,
        shiftRefundShare: Float = FloorTuning().shiftRefundShare,
        belts: List<ConveyorBelt> = listOf(
            ConveyorBelt(
                id = "belt",
                checkpoints = listOf(TileCoordinate(8, BELT_Y), TileCoordinate(20, BELT_Y))
            )
        )
    ): ShopFloor {
        val blueprint = ShopBlueprint(
            id = "sell",
            qualityThresholdPercent = 90f,
            shiftLengthSeconds = 600f,
            conveyorBelts = belts,
            floorTuning = FloorTuning(shiftRefundShare = shiftRefundShare)
        )
        return ShopFloor(
            blueprint = if (floorRect == null) blueprint else blueprint.copy(floor = floorRect),
            machineSpecsById = specs,
            snapshot = snapshot.copy(cash = cash),
            availableUpgradeIds = listOf(PRESS),
            events = ShopFloorEvents(EventBus().also { bus -> bus.subscribe { published += it } }) { "sell" }
        )
    }

    private val workers: Map<String, WorkerProfile> = listOf(
        WorkerProfile(
            id = WORKER,
            level = 1,
            hireCost = 85,
            walkSpeed = 200f,
            skin = "worker",
            roleProfiles = listOf(
                WorkerRoleProfile(role = WorkerRole.PRODUCER_OPERATOR, taskDurationSeconds = 1f)
            )
        )
    ).associateBy { it.id }

    private val specs: Map<String, MachineSpec> = listOf(
        MachineSpec(
            id = BENCH,
            level = 1,
            type = MachineType.PRODUCER,
            manuality = Manuality.HUMAN_OPERATED,
            skin = "bench",
            shape = listOf(MachineShapeTile(0, 0)),
            slots = listOf(
                MachineSlotSpec(x = 0, y = 0, side = Orientation.SOUTH, type = MachineSlotType.OPERATOR)
            ),
            minimumOperatorWorkerIds = listOf(WORKER),
            installCost = 50,
            operationDurationSeconds = 1f,
            upgradeTree = BinaryUpgradeTree(leftUpgradeId = PRESS),
            recipe = MachineRecipe(inputs = emptyList(), outputProductId = "wheel", durationSeconds = 1f)
        ),
        MachineSpec(
            id = PRESS,
            level = 1,
            type = MachineType.PRODUCER,
            manuality = Manuality.AUTOMATIC,
            skin = "press",
            shape = listOf(MachineShapeTile(0, 0)),
            installCost = 70,
            operationDurationSeconds = 5f,
            recipe = MachineRecipe(
                inputs = emptyList(),
                outputProductId = "wheel",
                durationSeconds = 5f,
                faultyProductCapacity = 3
            )
        ),
        MachineSpec(
            id = GATE,
            level = 1,
            type = MachineType.QA,
            manuality = Manuality.AUTOMATIC,
            skin = "gate",
            shape = listOf(MachineShapeTile(0, 0)),
            slots = listOf(MachineSlotSpec(x = 0, y = 0, side = Orientation.NORTH, type = MachineSlotType.QA)),
            installCost = 90,
            operationDurationSeconds = 1f,
            qaProfile = QaMachineProfile(
                inspectionDurationSeconds = 1f,
                detectionAccuracy = 1f,
                falsePositiveChance = 0f,
                faultyProductStrategy = FaultyProductStrategy.DESTROY
            )
        )
    ).associateBy { it.id }

    private companion object {
        const val WORKER = "hand"
        const val BENCH = "bench"
        const val PRESS = "press"
        const val GATE = "gate"
        const val BELT_Y = 12
    }
}
