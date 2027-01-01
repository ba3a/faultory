package com.faultory.core.graphics

import com.faultory.core.shop.BeltRidePhase
import com.faultory.core.shop.BeltTileShape
import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.InteractionRole
import com.faultory.core.shop.ActiveInteraction
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.QaInspectionState
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.ShopProduct
import com.faultory.core.shop.ShopProductState
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.UnitPhase
import com.faultory.core.shop.WorkerAnimationState
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Guards the editor against the runtime: an action a resolver can ask for but the catalog does not
 * list is an animation nobody can author, so it would silently never play.
 */
class SkinActionCatalogTest {
    @Test
    fun `every worker action a resolver can return is authorable`() {
        val standing = worker() to WorkerAnimationState()
        val walking = worker().copy(movementPath = listOf(TileCoordinate(5, 6)), movementProgress = 0.5f) to
            WorkerAnimationState()
        val riding = BeltRidePhase.entries.map { phase -> worker() to WorkerAnimationState(beltRidePhase = phase) }
        val phased = UnitPhase.entries.map { phase -> worker() to WorkerAnimationState(unitPhase = phase) }
        val pursuing = worker().copy(
            movementPath = listOf(TileCoordinate(5, 6)),
            movementProgress = 0.5f,
            pursuitTargetWorkerId = "worker-9"
        ) to WorkerAnimationState()

        (listOf(standing, walking, pursuing) + riding + phased).forEach { (placedObject, animation) ->
            val pastimes = listOf(
                SpriteAction.IDLE, SpriteAction.DRINK, SpriteAction.SIT, SpriteAction.PET,
                SpriteAction.WRITE, SpriteAction.BREAK
            )
            for (pastime in pastimes) {
                val action = WorkerActionResolver.actionFor(placedObject, animation, pastime)
                assertContains(SkinActionCatalog.worker, action)
            }
        }
    }

    @Test
    fun `every unit phase maps to its own action`() {
        val actions = UnitPhase.entries.map(WorkerActionResolver::actionFor)

        assertEquals(actions.distinct(), actions, "each phase needs a pose of its own")
        assertTrue(SkinActionCatalog.worker.containsAll(actions))
    }

    @Test
    fun `both halves of every authored interaction are authorable`() {
        val catalog = InteractionCatalog(
            interactions = listOf(
                InteractionDefinition(
                    id = InteractionIds.HAND_OFF,
                    initiatorAction = "hand_off_give",
                    recipientAction = "hand_off_take",
                    durationSeconds = 0.6f
                )
            )
        )
        val authorable = SkinActionCatalog.workerActions(catalog)

        InteractionRole.entries.forEach { role ->
            val animation = WorkerAnimationState(
                interaction = ActiveInteraction(
                    definitionId = InteractionIds.HAND_OFF,
                    partnerObjectId = "worker-2",
                    role = role,
                    durationSeconds = 0.6f,
                    transferSeconds = 0.3f
                )
            )
            val action = WorkerActionResolver.actionFor(worker(), animation, catalogLookup = catalog::find)
            assertContains(authorable, action)
        }
    }

    @Test
    fun `merging interactions keeps the base actions and adds no duplicates`() {
        val merged = SkinActionCatalog.workerActions(
            InteractionCatalog(
                interactions = listOf(
                    InteractionDefinition("a", "give", "take", 1f),
                    InteractionDefinition("b", "give", "take", 1f)
                )
            )
        )

        assertTrue(merged.containsAll(SkinActionCatalog.worker))
        assertEquals(merged.distinct(), merged)
        assertEquals(SkinActionCatalog.worker.size + 2, merged.size)
    }

    @Test
    fun `a missing interaction catalog leaves the base worker actions untouched`() {
        assertEquals(SkinActionCatalog.worker, SkinActionCatalog.workerActions(null))
    }

    @Test
    fun `every machine action a resolver can return is authorable`() {
        val machine = PlacedShopObject.Machine(
            id = "machine-1",
            catalogId = "camera-gate",
            position = TileCoordinate(5, 4),
            orientation = Orientation.NORTH
        )
        val producing = shopFloor(
            productionStates = listOf(
                com.faultory.core.shop.MachineProductionState(
                    machineId = machine.id,
                    productInstanceId = "product-1",
                    productId = "wheel"
                )
            )
        )
        val inspecting = shopFloor(inspections = listOf(inspection("product-1", inspectorId = machine.id)))
        val blocked = shopFloor(
            recipeStates = listOf(
                com.faultory.core.shop.MachineRecipeState(
                    machineId = machine.id,
                    outputQueue = MutableList(com.faultory.core.shop.FloorTuning().machineOutputQueueCap) { index ->
                        com.faultory.core.shop.QueuedMachineOutput(
                            productInstanceId = "product-$index",
                            productId = "wheel"
                        )
                    }
                )
            )
        )

        listOf(shopFloor(), producing, inspecting, blocked).forEach { floor ->
            assertContains(SkinActionCatalog.machine, MachineActionResolver.actionFor(floor, machine))
        }
        val brokenAction = MachineActionResolver.actionFor(producing, machine.copy(isBroken = true))
        assertEquals(SpriteAction.BROKEN.id, brokenAction)
        assertContains(SkinActionCatalog.machine, brokenAction)
    }

    @Test
    fun `every product action a resolver can return is authorable`() {
        val onBelt = product(ShopProductState.ON_BELT, tile = TileCoordinate(5, 5))
        val onFloor = product(ShopProductState.ON_FLOOR, tile = TileCoordinate(4, 4))
        val carried = product(ShopProductState.CARRIED, tile = null)

        val cases = listOf(
            shopFloor(products = listOf(onBelt)) to onBelt,
            shopFloor(products = listOf(onFloor)) to onFloor,
            shopFloor(products = listOf(carried), placements = listOf(worker())) to carried,
            shopFloor(
                products = listOf(carried),
                placements = listOf(worker()),
                inspections = listOf(inspection(carried.id))
            ) to carried,
            shopFloor(
                products = listOf(carried),
                placements = listOf(worker()),
                workerAnimations = mapOf("worker-1" to WorkerAnimationState(unitPhase = UnitPhase.DESTROYING_PRODUCT))
            ) to carried
        )

        cases.forEach { (floor, subject) ->
            assertContains(SkinActionCatalog.product, ProductActionResolver.actionFor(floor, subject))
        }
    }

    @Test
    fun `every belt tile shape is authorable`() {
        BeltTileShape.entries.forEach { shape ->
            assertContains(SkinActionCatalog.belt, SpriteAction.forBeltShape(shape).id)
        }
    }

    @Test
    fun `every building action a resolver can return is authorable`() {
        listOf(true, false).forEach { isLocked ->
            listOf(true, false).forEach { isWorking ->
                assertContains(SkinActionCatalog.building, BuildingActionResolver.actionFor(isLocked, isWorking))
            }
        }
    }

    @Test
    fun `a building works or idles by status, and a locked one is locked`() {
        assertEquals(SpriteAction.IDLE.id, BuildingActionResolver.actionFor(isLocked = false, isWorking = false))
        assertEquals(SpriteAction.WORKING.id, BuildingActionResolver.actionFor(isLocked = false, isWorking = true))
        assertEquals(SpriteAction.LOCKED.id, BuildingActionResolver.actionFor(isLocked = true, isWorking = true))
    }

    @Test
    fun `every interface action a resolver can return is authorable`() {
        for (isAvailable in listOf(true, false)) {
            for (isHovered in listOf(true, false)) {
                assertContains(SkinActionCatalog.ui, InterfaceActionResolver.actionFor(isAvailable, isHovered))
            }
        }
    }

    @Test
    fun `the product catalog covers both fault overlays`() {
        assertContains(SkinActionCatalog.product, SpriteAction.FAULT_DEFECT.id)
        assertContains(SkinActionCatalog.product, SpriteAction.FAULT_SABOTAGE.id)
    }

    @Test
    fun `every catalog leads with idle so a minimal skin still renders`() {
        listOf(
            SkinActionCatalog.worker,
            SkinActionCatalog.machine,
            SkinActionCatalog.product,
            SkinActionCatalog.belt,
            SkinActionCatalog.ui,
            SkinActionCatalog.building,
            SkinActionCatalog.vehicle,
            SkinActionCatalog.prop
        ).forEach { actions ->
            assertTrue(actions.first() == SpriteAction.IDLE.id, "expected idle first in $actions")
            assertTrue(actions.distinct() == actions, "expected no duplicates in $actions")
        }
    }

    private fun worker() = PlacedShopObject.Worker(
        id = "worker-1",
        catalogId = "line-inspector",
        position = TileCoordinate(5, 5),
        orientation = Orientation.SOUTH
    )

    private fun product(state: ShopProductState, tile: TileCoordinate?) = ShopProduct(
        id = "product-1",
        productId = "wheel",
        sourceMachineId = "wheel-press",
        state = state,
        tile = tile,
        carrierWorkerId = "worker-1".takeIf { state == ShopProductState.CARRIED },
        holderObjectId = "worker-1".takeIf { state == ShopProductState.CARRIED }
    )

    private fun inspection(productId: String, inspectorId: String = "worker-1") = QaInspectionState(
        inspectorObjectId = inspectorId,
        productId = productId,
        beltTile = TileCoordinate(5, 5)
    )

    private fun shopFloor(
        products: List<ShopProduct> = emptyList(),
        placements: List<PlacedShopObject> = emptyList(),
        inspections: List<QaInspectionState> = emptyList(),
        productionStates: List<com.faultory.core.shop.MachineProductionState> = emptyList(),
        recipeStates: List<com.faultory.core.shop.MachineRecipeState> = emptyList(),
        workerAnimations: Map<String, WorkerAnimationState> = emptyMap()
    ) = ShopFloor(
        blueprint = ShopBlueprint(
            id = "test",
            qualityThresholdPercent = 90f,
            shiftLengthSeconds = 60f,
            conveyorBelts = listOf(
                ConveyorBelt(
                    id = "belt-1",
                    checkpoints = listOf(TileCoordinate(5, 5), TileCoordinate(7, 5))
                )
            )
        ),
        machineSpecsById = emptyMap(),
        snapshot = ShopFloorSnapshot(
            placements = placements,
            products = products,
            machineProductionStates = productionStates,
            qaInspectionStates = inspections,
            machineRecipeStates = recipeStates,
            workerAnimationStates = workerAnimations
        )
    )
}
