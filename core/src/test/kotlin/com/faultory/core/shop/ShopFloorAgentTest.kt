package com.faultory.core.shop

import com.faultory.core.TestAssets
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.LevelWave
import com.faultory.core.content.MachineSlotType
import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.VisitorDefinition
import com.faultory.core.content.VisitorGroup
import com.faultory.core.content.WaveContent
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.CostumePutOnEvent
import com.faultory.core.encounters.CostumeTakenOffEvent
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.ProductDestroyedEvent
import com.faultory.core.encounters.ProductHandedOverEvent
import com.faultory.core.encounters.ProductPlacedOnBeltEvent
import com.faultory.core.encounters.ProductPlacedOnFloorEvent
import com.faultory.core.encounters.ProductionCancelledEvent
import com.faultory.core.encounters.PursuitAbandonedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.VisitorReachedTargetEvent
import com.faultory.core.encounters.WorkerReturnedEvent
import com.faultory.core.encounters.WorkerTakenEvent
import com.faultory.core.shop.systems.ChanceKind
import com.faultory.core.shop.systems.ChanceOracle
import com.faultory.core.shop.systems.RandomChanceOracle
import com.faultory.core.shop.systems.WaveSchedule
import com.faultory.core.shop.systems.chanceOracle
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Whom agents take, what happens to the job of that worker, and what holds an agent up. */
class ShopFloorAgentTest {
    private val shopCatalog = FileSystemContentSource(TestAssets.root).load().shopCatalog
    private val profiles = shopCatalog.workers.associateBy { it.id }
    private val costumes = shopCatalog.costumes.associateBy { it.id }

    /** Every product takes longer than a test, unless the test is about products. */
    private val machinesById = shopCatalog.machines
        .map { it.copy(recipe = it.recipe?.copy(durationSeconds = 1000f)) }
        .associateBy { it.id }

    /** [agents] come in at once at the door in the west. */
    private inner class Rig(
        placements: List<PlacedShopObject> = emptyList(),
        agents: Int = 1,
        waveAt: Float = 0f,
        belts: List<ConveyorBelt> = emptyList(),
        seed: Int = 1,
        cash: Int = 500,
        snapshot: ShopFloorSnapshot = ShopFloorSnapshot(placements = placements, cash = cash),
        chance: ChanceOracle = chanceOracle { _, _ -> false }
    ) {
        val log = mutableListOf<Pair<Float, GameEvent>>()
        var seconds = 0f
        val floor = ShopFloor(
            blueprint = ShopBlueprint(
                id = "agent-test",
                qualityThresholdPercent = 65f,
                shiftLengthSeconds = 300f,
                floor = TileRect(0, 0, 30, 12),
                conveyorBelts = belts,
                doors = listOf(ShopDoor("west", door, Orientation.WEST)),
                floorTuning = FloorTuning()
            ),
            machineSpecsById = machinesById,
            snapshot = snapshot,
            waveSchedule = WaveSchedule(
                if (agents == 0) emptyList() else {
                    val group = VisitorGroup(KIND, agents, "west")
                    listOf(LevelWave("raid", waveAt, 0f, WaveContent.Visitors(listOf(group))))
                },
                mapOf(KIND to VisitorDefinition(KIND, KIND, 60f, VisitorBehaviour.TakeAway()))
            ),
            random = Random(seed),
            chanceOracle = chance,
            events = ShopFloorEvents { "test" }.apply { observe { log += seconds to it } },
            costumesById = costumes
        )

        val visitors get() = floor.snapshot().visitors.visitors
        val absent get() = floor.snapshot().absentWorkers
        val taken get() = all<WorkerTakenEvent>()
        val returned get() = all<WorkerReturnedEvent>()

        fun worker(id: String) = floor.findObjectById(id) as PlacedShopObject.Worker

        fun run(duration: Float) = repeat((duration / STEP).toInt()) { step() }

        fun step() {
            seconds += STEP
            floor.update(STEP, profiles)
        }

        fun runUntil(limitSeconds: Float = 60f, isDone: () -> Boolean) {
            val end = seconds + limitSeconds
            do step() while (!isDone() && seconds < end)
            assertTrue(isDone(), "not within $limitSeconds s: ${floor.snapshot()}")
        }

        /** Runs until the one taken worker is off the floor, and returns that moment. */
        fun runUntilGone(): Float {
            runUntil { absent.any { !it.isWalkingOut } }
            return seconds
        }

        inline fun <reified T : GameEvent> all(): List<Pair<Float, T>> =
            log.mapNotNull { (at, event) -> (event as? T)?.let { at to it } }
    }

    private fun press(id: String, tile: TileCoordinate) = listOf(
        PlacedShopObject.Machine("$id-press", "wheel-press", tile, Orientation.NORTH),
        PlacedShopObject.Worker(
            id = id,
            catalogId = "anywork-1",
            position = tile + Orientation.NORTH.step(),
            assignedMachineId = "$id-press",
            assignedSlotIndex = 0,
            workerRole = WorkerRole.PRODUCER_OPERATOR
        )
    )

    private fun bystander(id: String, tile: TileCoordinate) =
        PlacedShopObject.Worker(id, "target-intern", tile, orientation = Orientation.NORTH)

    private fun guard(id: String, tile: TileCoordinate, deskId: String? = null) = PlacedShopObject.Worker(
        id = id,
        catalogId = "shop-guard",
        position = tile,
        assignedMachineId = deskId,
        assignedSlotIndex = deskId?.let { 0 },
        workerRole = WorkerRole.SECURITY
    )

    /** Without a worker to take, an agent walks away from the door. */
    private val eastward = chanceOracle(pick = { it - 1 }) { _, _ -> false }

    private fun staffedDesk(tile: TileCoordinate) = listOf(
        PlacedShopObject.Machine("desk", "paperwork-desk", tile, Orientation.NORTH),
        guard("desk-guard", tile + Orientation.SOUTH.step(), deskId = "desk")
    )

    // --- taking and coming back ---

    @Test
    fun `a taken worker comes back 25 s after leaving and works at the old machine again`() {
        val rig = Rig(press("operator", TileCoordinate(5, 5)))
        rig.runUntil { rig.taken.isNotEmpty() }
        assertEquals("operator", rig.taken.single().second.objectId)
        assertNull(rig.worker("operator").assignedMachineId)
        assertNull(rig.floor.machineProductionStateFor("operator-press"))
        assertEquals("operator-press", rig.all<ProductionCancelledEvent>().single().second.machineId)

        val goneAt = rig.runUntilGone()
        assertNull(rig.floor.findObjectById("operator"))

        rig.runUntil { rig.returned.isNotEmpty() }
        val (at, event) = rig.returned.single()
        assertEquals(25f, at - goneAt, TOLERANCE)
        assertEquals(door, event.tile)
        rig.runUntil { rig.floor.machineProductionStateFor("operator-press") != null }
        assertEquals(TileCoordinate(5, 6), rig.worker("operator").position)
        assertTrue(rig.visitors.isEmpty() && rig.absent.isEmpty())
    }

    @Test
    fun `in every seed each taken worker is back 25 s after leaving, each agent took one, and no one took the same`() {
        for (seed in 1..30) {
            val workers = press("a", TileCoordinate(6, 3)) + press("b", TileCoordinate(9, 6)) +
                bystander("c", TileCoordinate(4, 8)) + guard("d", TileCoordinate(12, 4))
            val rig = Rig(workers, agents = 2, seed = seed, chance = RandomChanceOracle(Random(seed)))
            val goneAt = HashMap<String, Float>()
            repeat((100f / STEP).toInt()) {
                rig.step()
                rig.absent.filter { !it.isWalkingOut }.forEach { goneAt.putIfAbsent(it.worker.id, rig.seconds) }
            }
            val taken = rig.taken.map { it.second }
            assertEquals(2, taken.map { it.visitorObjectId }.distinct().size, "seed $seed: $taken")
            assertEquals(2, taken.map { it.objectId }.distinct().size, "seed $seed: $taken")
            assertEquals(2, taken.size)
            for ((at, event) in rig.returned) {
                assertEquals(25f, at - goneAt.getValue(event.objectId), 1f, "seed $seed: $event")
            }
            assertEquals(taken.map { it.objectId }.toSet(), rig.returned.map { it.second.objectId }.toSet())
        }
    }

    @Test
    fun `a reload on the way out or while away changes nothing`() {
        for (isGone in listOf(false, true)) {
            val before = Rig(press("operator", TileCoordinate(5, 5)))
            val goneAt = if (isGone) before.runUntilGone() else null
            if (isGone) before.run(10f) else before.runUntil { before.taken.isNotEmpty() }

            val after = Rig(agents = 0, snapshot = reloaded(before.floor.snapshot()))
            assertEquals(before.absent, after.absent)
            after.seconds = before.seconds
            val leftAt = goneAt ?: after.runUntilGone()
            after.runUntil { after.returned.isNotEmpty() }
            assertEquals(25f, after.seconds - leftAt, TOLERANCE)
            assertEquals("operator-press", after.worker("operator").assignedMachineId)
        }
    }

    @Test
    fun `whoever lost the place is idle on return`() {
        val rig = Rig(press("operator", TileCoordinate(5, 5)))
        rig.runUntilGone()
        val hired = rig.floor.purchaseAndPlace(
            PlacedShopObjectKind.WORKER, "anywork-1", TileCoordinate(7, 8), profiles
        ).let { assertIs<PurchaseResult.Success>(it).placedObject }
        assertEquals(0, rig.floor.autoAssign(profiles), "the machine waits for its operator")
        assertIs<WorkerAssignmentResult.Success>(
            rig.floor.assignWorkerToMachine(hired.id, "operator-press", profiles)
        )

        rig.runUntil { rig.returned.isNotEmpty() }

        val operator = rig.worker("operator")
        assertNull(operator.assignedMachineId)
        assertNull(operator.qaPostTile)
        assertTrue("operator" in rig.floor.idleWorkerIds())
        assertEquals("operator-press", rig.worker(hired.id).assignedMachineId)
    }

    @Test
    fun `a machine sold while its operator is away leaves the operator idle, even when the id is used again`() {
        val rig = Rig(press("operator", TileCoordinate(5, 5)))
        rig.runUntilGone()
        assertEquals(setOf("operator-press"), rig.floor.waitingMachineIds)
        assertNotNull(rig.floor.sell("operator-press", isShiftStarted = true))
        assertTrue(rig.floor.waitingMachineIds.isEmpty())

        rig.runUntil { rig.returned.isNotEmpty() }

        assertNull(rig.worker("operator").assignedMachineId)
    }

    @Test
    fun `a QA worker drops the inspected product on the belt and comes back to the post`() {
        val post = TileCoordinate(6, 6)
        val belt = TileCoordinate(6, 7)
        val inspector = PlacedShopObject.Worker(
            "qa", "target-intern", post, Orientation.NORTH, qaPostTile = post, workerRole = WorkerRole.QA
        )
        val product = ShopProduct(
            "p", "wheel", "press", state = ShopProductState.ON_BELT, tile = belt, holderObjectId = "qa"
        )
        val rig = Rig(
            belts = listOf(ConveyorBelt("b", listOf(TileCoordinate(4, 7), TileCoordinate(29, 7)))),
            snapshot = ShopFloorSnapshot(
                placements = listOf(inspector),
                products = listOf(product),
                qaInspectionStates = listOf(QaInspectionState("qa", "p", belt))
            )
        )
        rig.runUntil { rig.taken.isNotEmpty() }
        assertEquals(belt, rig.all<ProductPlacedOnBeltEvent>().single().second.tile)
        assertTrue(rig.floor.snapshot().qaInspectionStates.isEmpty())
        assertTrue(rig.all<ProductDestroyedEvent>().isEmpty())

        rig.runUntil { rig.returned.isNotEmpty() }
        rig.runUntil { rig.worker("qa").position == post && rig.worker("qa").movementPath.isEmpty() }
        assertEquals(post, rig.worker("qa").qaPostTile)
    }

    @Test
    fun `a carried product stays on the floor`() {
        val carrier = bystander("carrier", TileCoordinate(5, 5)).copy(carriedProductId = "p")
        val product = ShopProduct("p", "wheel", "press", state = ShopProductState.CARRIED, carrierWorkerId = "carrier")
        val rig = Rig(snapshot = ShopFloorSnapshot(placements = listOf(carrier), products = listOf(product)))

        rig.runUntil { rig.taken.isNotEmpty() }

        val dropped = rig.all<ProductPlacedOnFloorEvent>().single().second
        assertEquals("p", dropped.productInstanceId)
        assertEquals(ShopProductState.ON_FLOOR, rig.floor.activeProducts.single().state)
        assertNull(rig.worker("carrier").carriedProductId)
    }

    @Test
    fun `a pursuit ends when the guard is taken`() {
        val chaser = guard("chaser", TileCoordinate(5, 5)).copy(pursuitTargetWorkerId = "chased")
        val rig = Rig(listOf(chaser, bystander("chased", TileCoordinate(25, 10))))

        rig.runUntil { rig.taken.isNotEmpty() || rig.all<PursuitAbandonedEvent>().isNotEmpty() }

        assertEquals("chaser", rig.all<PursuitAbandonedEvent>().single().second.objectId)
        assertNull(rig.worker("chaser").pursuitTargetWorkerId)
    }

    @Test
    fun `an absent worker is staff, has no price and takes no command`() {
        val rig = Rig(press("operator", TileCoordinate(5, 5)))
        val staffing = rig.floor.staffing()
        for (isGone in listOf(false, true)) {
            rig.runUntil { rig.absent.any { it.isWalkingOut != isGone } }
            assertEquals(staffing, rig.floor.staffing())
            assertNull(rig.floor.saleQuote("operator", isShiftStarted = true))
            assertNull(rig.floor.sell("operator", isShiftStarted = true))
            assertFalse(rig.floor.putOnCostume("operator", COSTUME))
            assertTrue("operator" !in rig.floor.idleWorkerIds())
            assertIs<WorkerAssignmentResult.Failure>(
                rig.floor.assignWorkerToMachine("operator", "operator-press", profiles)
            )
        }
    }

    @Test
    fun `the id of an absent worker is not given to anyone else after a reload`() {
        val away = AbsentWorker(bystander("worker-7", TileCoordinate(3, 3)), remainingSeconds = 20f)
        val rig = Rig(agents = 0, snapshot = ShopFloorSnapshot(absentWorkers = listOf(away), cash = 500))

        val hired = rig.floor.purchaseAndPlace(
            PlacedShopObjectKind.WORKER, "anywork-1", TileCoordinate(7, 8), profiles
        )

        assertNotEquals("worker-7", assertIs<PurchaseResult.Success>(hired).placedObject.id)
        assertTrue(assertIs<PurchaseResult.Success>(hired).placedObject.id.endsWith("8"))
    }

    @Test
    fun `a worker waits outside until the door is free`() {
        val away = AbsentWorker(bystander("away", door), remainingSeconds = 1f)
        val blocker = bystander("blocker", door)
        val rig = Rig(
            agents = 0,
            snapshot = ShopFloorSnapshot(placements = listOf(blocker), absentWorkers = listOf(away))
        )
        rig.runUntil { rig.returned.isNotEmpty() }
        assertNotEquals(door, rig.worker("blocker").position)
        assertEquals(door, rig.returned.single().second.tile)
    }

    // --- whom an agent takes ---

    @Test
    fun `two agents and one worker, one takes the worker and the other leaves after 20 s`() {
        val rig = Rig(listOf(bystander("only", TileCoordinate(5, 5))), agents = 2)
        rig.runUntil { rig.taken.isNotEmpty() }
        val taker = rig.taken.single().second.visitorObjectId
        rig.runUntil { rig.visitors.none { it.workerId == taker } }

        val other = rig.visitors.single()
        assertNull(other.targetObjectId)
        rig.runUntil { rig.visitors.single().phase == VisitorPhase.LEAVING }
        assertEquals(20f, rig.seconds, 1f)
        rig.runUntil { rig.visitors.isEmpty() }
        assertEquals(1, rig.taken.size)
    }

    @Test
    fun `an agent takes no cleaner and no visitor and nobody in a costume`() {
        val cleaner = PlacedShopObject.Worker(
            "cleaner", "cleaner-basic", TileCoordinate(4, 5), workerRole = WorkerRole.CLEANER, isSpawned = true
        )
        val robot = bystander("robot", TileCoordinate(5, 4)).copy(costumeId = COSTUME)
        val rig = Rig(listOf(cleaner, robot), agents = 2)

        rig.runUntil { rig.visitors.isEmpty() }

        assertTrue(rig.taken.isEmpty())
    }

    @Test
    fun `an agent lets go of a target who puts a costume on`() {
        val rig = Rig(listOf(bystander("worker", TileCoordinate(7, 5))))
        rig.runUntil { rig.visitors.single().targetObjectId == "worker" }
        assertTrue(rig.floor.putOnCostume("worker", COSTUME))

        rig.runUntil { rig.visitors.isEmpty() }

        assertTrue(rig.taken.isEmpty())
    }

    @Test
    fun `an agent who checks papers stays 3 s at a machine and then takes the worker`() {
        val rig = Rig(
            press("operator", TileCoordinate(6, 5)),
            chance = chanceOracle { kind, _ -> kind == ChanceKind.PAPER_CHECK }
        )
        rig.runUntil { rig.visitors.single().phase == VisitorPhase.STAYING }
        val startedAt = rig.seconds
        assertTrue(rig.floor.isWriting(rig.visitors.single().workerId))
        rig.runUntil { rig.visitors.single().phase != VisitorPhase.STAYING }
        assertEquals(3f, rig.seconds - startedAt, TOLERANCE)
        rig.runUntil { rig.taken.isNotEmpty() }
        assertEquals(1, rig.all<VisitorReachedTargetEvent>().size)
    }

    // --- the paperwork desk ---

    @Test
    fun `a staffed desk holds an agent 15 s, one at a time and once, and keeps its guard`() {
        val held = (1..10).map { seed ->
            val random = RandomChanceOracle(Random(seed))
            val rig = Rig(
                staffedDesk(TileCoordinate(4, 5)),
                agents = 2,
                chance = chanceOracle(pick = { random.pick(ChanceKind.VISITOR_TARGET, it) }) { _, _ -> false }
            )
            val heldSeconds = HashMap<String, Float>()
            rig.runUntil { rig.visitors.size == 2 }
            while (rig.visitors.isNotEmpty()) {
                rig.step()
                val atDesk = rig.visitors.filter { it.phase == VisitorPhase.STAYING }
                assertTrue(atDesk.size <= 1, "$atDesk")
                atDesk.forEach { heldSeconds.merge(it.workerId, STEP, Float::plus) }
                assertEquals(TileCoordinate(4, 4), rig.worker("desk-guard").position)
                assertTrue(rig.seconds < 120f)
            }
            assertEquals(heldSeconds.size, rig.all<VisitorReachedTargetEvent>().size)
            heldSeconds.values.forEach { assertEquals(15f, it, TOLERANCE) }
            assertTrue(rig.taken.isEmpty())
            heldSeconds.size
        }
        assertTrue(held.all { it >= 1 } && 2 in held, "$held")
    }

    @Test
    fun `a desk without a guard holds nobody`() {
        val rig = Rig(listOf(PlacedShopObject.Machine("desk", "paperwork-desk", TileCoordinate(4, 5))))

        rig.runUntil { rig.visitors.isEmpty() }

        assertTrue(rig.all<VisitorReachedTargetEvent>().isEmpty())
    }

    @Test
    fun `a desk works with its guard on each side`() {
        for (side in Orientation.entries) {
            val desk = PlacedShopObject.Machine("desk", "paperwork-desk", TileCoordinate(6, 5), side)
            val rig = Rig(listOf(desk, guard("desk-guard", TileCoordinate(14, 8))), waveAt = 10f, chance = eastward)
            assertIs<WorkerAssignmentResult.Success>(
                rig.floor.assignWorkerToMachine("desk-guard", "desk", profiles), "$side"
            )
            val slot = rig.floor.slotPositionsFor(desk, MachineSlotType.OPERATOR).single()

            rig.runUntil { rig.all<VisitorReachedTargetEvent>().isNotEmpty() || rig.taken.isNotEmpty() }

            assertEquals(slot.accessTile, rig.worker("desk-guard").position, "$side")
            assertTrue(rig.taken.isEmpty(), "$side")
        }
    }

    @Test
    fun `beside a wall the desk turns until its guard has room`() {
        val rig = Rig(agents = 0)
        for (corner in listOf(TileCoordinate(0, 0), TileCoordinate(29, 11))) {
            val result = rig.floor.purchaseAndPlace(
                PlacedShopObjectKind.MACHINE, "paperwork-desk", corner, profiles
            )
            val desk = assertIs<PurchaseResult.Success>(result).placedObject
            val slot = rig.floor.slotPositionsFor(
                desk, MachineSlotType.OPERATOR
            ).single().accessTile
            assertTrue(rig.floor.grid.isBuildable(slot), "$corner: $slot")
        }
    }

    @Test
    fun `a guard at the desk neither roams nor pursues`() {
        val saboteur = press("saboteur", TileCoordinate(7, 5))
        val desk = staffedDesk(TileCoordinate(5, 6))
        val rig = Rig(desk + saboteur, agents = 0, chance = chanceOracle { kind, _ -> kind == ChanceKind.SABOTAGE })
        rig.run(60f)
        assertEquals(TileCoordinate(5, 5), rig.worker("desk-guard").position)
        assertNull(rig.worker("desk-guard").pursuitTargetWorkerId)

        // Without the desk, the same guard goes after the same saboteur.
        val free = Rig(
            listOf(guard("desk-guard", TileCoordinate(5, 5))) + saboteur,
            agents = 0,
            chance = chanceOracle { kind, _ -> kind == ChanceKind.SABOTAGE }
        )
        free.runUntil { free.worker("desk-guard").pursuitTargetWorkerId != null }
    }

    @Test
    fun `a guard sent to the desk in a pursuit gives the pursuit up`() {
        val chaser = guard("desk-guard", TileCoordinate(8, 8)).copy(pursuitTargetWorkerId = "chased")
        val desk = PlacedShopObject.Machine("desk", "paperwork-desk", TileCoordinate(5, 5), Orientation.NORTH)
        val rig = Rig(listOf(chaser, desk) + press("chased", TileCoordinate(20, 5)), agents = 0)
        rig.floor.state.updateWorker("desk-guard") {
            it.assignedMachineId = "desk"
            it.assignedSlotIndex = 0
        }

        rig.runUntil { rig.worker("desk-guard").position == TileCoordinate(5, 4) }

        assertNull(rig.worker("desk-guard").pursuitTargetWorkerId)
        assertEquals(1, rig.all<PursuitAbandonedEvent>().size)
    }

    // --- nobody gives a product or a job to a worker who is not available ---

    private fun cleanerWithProduct(tile: TileCoordinate) = PlacedShopObject.Worker(
        "cleaner", "cleaner-basic", tile,
        carriedProductId = "p", workerRole = WorkerRole.CLEANER, isSpawned = true
    )

    private val carriedByCleaner = ShopProduct(
        "p", "wheel", "press",
        state = ShopProductState.CARRIED, carrierWorkerId = "cleaner", holderObjectId = "cleaner"
    )

    @Test
    fun `a cleaner gives nothing to a worker who is walked out`() {
        // Every tile beside the way out, and one from which the cleaner has to walk to the worker.
        val besideTheWay = (0..6).flatMap { listOf(TileCoordinate(it, 3), TileCoordinate(it, 5)) }
        val cleanerTiles = besideTheWay + TileCoordinate(9, 9)
        for (tile in cleanerTiles) {
            val leaving = bystander("leaving", TileCoordinate(6, 4))
            val rig = Rig(
                agents = 0,
                snapshot = ShopFloorSnapshot(
                    placements = listOf(leaving, cleanerWithProduct(tile)),
                    products = listOf(carriedByCleaner),
                    absentWorkers = listOf(AbsentWorker(leaving, remainingSeconds = 25f, isWalkingOut = true))
                )
            )
            rig.runUntilGone()
            assertTrue(rig.all<ProductHandedOverEvent>().isEmpty(), "$tile")
            val product = rig.floor.activeProducts.singleOrNull()
            val carrierId = product?.carrierWorkerId
            assertTrue(carrierId == null || rig.floor.findObjectById(carrierId) != null, "$tile: $product")
            assertTrue(product != null || rig.all<ProductDestroyedEvent>().isNotEmpty(), "$tile")
        }
    }

    @Test
    fun `whatever a worker still holds at the door stays in the shop`() {
        val leaving = bystander("leaving", TileCoordinate(1, 4))
        val rig = Rig(
            agents = 0,
            snapshot = ShopFloorSnapshot(
                placements = listOf(leaving.copy(carriedProductId = "p")),
                products = listOf(carriedByCleaner.copy(carrierWorkerId = "leaving", holderObjectId = "leaving")),
                absentWorkers = listOf(AbsentWorker(leaving, remainingSeconds = 25f, isWalkingOut = true))
            )
        )

        rig.runUntilGone()

        assertEquals("p", rig.all<ProductPlacedOnFloorEvent>().single().second.productInstanceId)
        val product = rig.floor.activeProducts.single()
        assertEquals(ShopProductState.ON_FLOOR, product.state)
        assertNull(product.carrierWorkerId)
    }

    @Test
    fun `a cleaner gives nothing to a guard at a desk`() {
        val belt = ConveyorBelt("b", listOf(TileCoordinate(1, 9), TileCoordinate(29, 9)))
        // Beside the guard, and where the cleaner has to walk to them.
        for (tile in listOf(TileCoordinate(4, 5), TileCoordinate(12, 3))) {
            val rig = Rig(
                agents = 0,
                belts = listOf(belt),
                snapshot = ShopFloorSnapshot(
                    placements = staffedDesk(TileCoordinate(5, 6)) + cleanerWithProduct(tile),
                    products = listOf(carriedByCleaner)
                )
            )
            repeat((20f / STEP).toInt()) {
                rig.step()
                assertEquals(TileCoordinate(5, 5), rig.worker("desk-guard").position, "$tile")
                assertNull(rig.worker("desk-guard").carriedProductId, "$tile")
            }
        }
    }

    @Test
    fun `a guard who is about to get a product from a cleaner cannot be sent to a desk yet`() {
        val idle = guard("idle", TileCoordinate(5, 5))
        val desk = PlacedShopObject.Machine("desk", "paperwork-desk", TileCoordinate(5, 6), Orientation.NORTH)
        val rig = Rig(
            agents = 0,
            snapshot = ShopFloorSnapshot(
                placements = listOf(idle, desk, cleanerWithProduct(TileCoordinate(4, 5))),
                products = listOf(carriedByCleaner)
            )
        )
        rig.step()
        assertNotNull(rig.floor.workerAnimationState("idle").interaction)

        val result = rig.floor.assignWorkerToMachine("idle", "desk", profiles)

        assertEquals(WorkerAssignmentResult.Failure(WorkerAssignmentFailureReason.WORKER_BUSY), result)
        assertTrue("idle" !in rig.floor.idleWorkerIds())
    }

    // --- the costume ---

    @Test
    fun `a costume costs its price, slows production to 70 percent and pays nothing back`() {
        val rig = Rig(press("operator", TileCoordinate(5, 5)), agents = 0, cash = 20)
        val price = rig.floor.saleQuote("operator", isShiftStarted = false)
        assertEquals(listOf(COSTUME), rig.floor.costumeOptionsFor("operator").map { it.id })
        assertTrue(rig.floor.putOnCostume("operator", COSTUME))
        assertEquals(0, rig.floor.cash)
        assertEquals(-20, rig.all<CostumePutOnEvent>().single().second.cashChange)
        assertTrue(rig.floor.costumeOptionsFor("operator").isEmpty())
        assertFalse(rig.floor.putOnCostume("operator", COSTUME))
        assertEquals(price, rig.floor.saleQuote("operator", isShiftStarted = false))

        fun progress(): Float = rig.floor.machineProductionStateFor("operator-press")!!.progressSeconds
        rig.run(1f)
        val dressed = Rig(agents = 0, snapshot = reloaded(rig.floor.snapshot()))
        assertEquals(COSTUME, dressed.worker("operator").costumeId)
        val before = progress()
        rig.run(1f)
        assertEquals(0.7f, progress() - before, 0.001f)

        assertTrue(rig.floor.takeOffCostume("operator"))
        assertFalse(rig.floor.takeOffCostume("operator"))
        assertEquals(0, rig.floor.cash)
        assertEquals(COSTUME, rig.all<CostumeTakenOffEvent>().single().second.costumeId)
        assertFalse(rig.floor.putOnCostume("operator", COSTUME), "there is no cash")
        val undressed = progress()
        rig.run(1f)
        assertEquals(1f, progress() - undressed, 0.001f)
    }

    @Test
    fun `only a hired worker wears a costume`() {
        val visitor = bystander("guest", TileCoordinate(4, 4)).copy(isSpawned = true)
        val rig = Rig(press("operator", TileCoordinate(8, 5)) + visitor, agents = 0)
        for (id in listOf("guest", "operator-press", "nobody")) {
            assertTrue(rig.floor.costumeOptionsFor(id).isEmpty())
            assertFalse(rig.floor.putOnCostume(id, COSTUME))
        }
        assertFalse(rig.floor.putOnCostume("operator", "no-such-costume"))
    }

    private fun reloaded(snapshot: ShopFloorSnapshot): ShopFloorSnapshot {
        val json = FaultoryJson.instance
        return json.decodeFromString(
            ShopFloorSnapshot.serializer(),
            json.encodeToString(ShopFloorSnapshot.serializer(), snapshot)
        )
    }

    private companion object {
        const val KIND = "agent"
        const val COSTUME = "robot-costume"
        const val STEP = 0.05f
        const val TOLERANCE = 0.11f
        val door = TileCoordinate(0, 4)
    }
}
