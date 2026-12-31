package com.faultory.core.shop

import com.faultory.core.TestAssets
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.FixtureProfile
import com.faultory.core.content.LevelWave
import com.faultory.core.content.MachineRecipe
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.RecipeInput
import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.VisitorDefinition
import com.faultory.core.content.VisitorGroup
import com.faultory.core.content.WaveContent
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.MachineInputLoadedEvent
import com.faultory.core.encounters.ProductShippedEvent
import com.faultory.core.encounters.ProductionStartedEvent
import com.faultory.core.encounters.QaInspectionCompletedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.VisitorLeftEvent
import com.faultory.core.encounters.VisitorReachedTargetEvent
import com.faultory.core.encounters.WorkerBoardedBeltEvent
import com.faultory.core.graphics.MachineActionResolver
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.screens.shopfloor.ShopFloorFrameFactory
import com.faultory.core.screens.shopfloor.ShopFloorGeometry
import com.faultory.core.shop.systems.ChanceKind
import com.faultory.core.shop.systems.ChanceOracle
import com.faultory.core.shop.systems.WaveSchedule
import com.faultory.core.shop.systems.chanceOracle
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a cat sits on, what stops under it, and how a cardboard box keeps it away. */
class ShopFloorCatTest {
    private val shopCatalog = FileSystemContentSource(TestAssets.root).load().shopCatalog
    private val profiles = shopCatalog.workers.associateBy { it.id }
    private val packer = MachineSpec(
        id = "packer",
        level = 1,
        type = MachineType.PRODUCER,
        manuality = Manuality.AUTOMATIC,
        skin = "packer",
        installCost = 10,
        operationDurationSeconds = 5f,
        recipe = MachineRecipe(listOf(RecipeInput("wheel", 1)), "servo", durationSeconds = 5f, defectChance = 0f)
    )
    private val machinesById = (shopCatalog.machines + packer).associateBy { it.id }
    private val cat = VisitorDefinition("cat", "cat", visitSeconds = 200f, behaviour = VisitorBehaviour.SitAround())

    /** [cats] come in at once at the door in the west. The belt crosses the whole floor at y = 8. */
    private inner class Rig(
        placements: List<PlacedShopObject>,
        snapshot: ShopFloorSnapshot = ShopFloorSnapshot(placements = placements),
        cats: Int = 1,
        visit: VisitorDefinition = cat,
        hasBelt: Boolean = true,
        chance: ChanceOracle = chanceOracle { _, _ -> false }
    ) {
        val log = mutableListOf<Pair<Float, GameEvent>>()
        var seconds = 0f
        val floor: ShopFloor = ShopFloor(
            blueprint = ShopBlueprint(
                id = "cat-test",
                qualityThresholdPercent = 65f,
                shiftLengthSeconds = 200f,
                floor = TileRect(0, 0, 40, 12),
                conveyorBelts = listOf(
                    ConveyorBelt("belt", listOf(TileCoordinate(BELT_START, BELT_Y), TileCoordinate(39, BELT_Y)))
                ).filter { hasBelt },
                doors = listOf(ShopDoor("west", door, Orientation.WEST)),
                floorTuning = FloorTuning(conveyorSpeedTilesPerSecond = 2.5f)
            ),
            machineSpecsById = machinesById,
            snapshot = snapshot,
            waveSchedule = WaveSchedule(
                listOf(LevelWave("cats", 0f, 0f, WaveContent.Visitors(listOf(VisitorGroup("cat", cats, "west"))))),
                mapOf("cat" to visit)
            ),
            random = Random(1),
            chanceOracle = chance,
            events = ShopFloorEvents { "test" }.apply { observe { log += seconds to it } }
        )

        val cats get() = floor.snapshot().visitors.visitors

        fun run(duration: Float) = repeat((duration / STEP).toInt()) { step() }

        fun step() {
            seconds += STEP
            floor.update(STEP, profiles)
        }

        fun runUntil(limitSeconds: Float = 60f, isDone: () -> Boolean) {
            val end = seconds + limitSeconds
            while (!isDone() && seconds < end) step()
            assertTrue(isDone(), "not within $limitSeconds s: $cats")
        }

        fun runUntilSitting(count: Int = 1) = runUntil { floor.sittingCatIds.size == count }

        inline fun <reified T : GameEvent> all(): List<Pair<Float, T>> =
            log.mapNotNull { (at, event) -> (event as? T)?.let { at to it } }

        fun progress(machineId: String) = floor.machineProductionStateFor(machineId)!!.progressSeconds
    }

    private fun press(id: String, tile: TileCoordinate, isStaffed: Boolean = true) = listOfNotNull(
        PlacedShopObject.Machine(id, "wheel-press", tile, Orientation.NORTH),
        PlacedShopObject.Worker(
            id = "$id-operator",
            catalogId = "anywork-1",
            position = tile + Orientation.NORTH.step(),
            assignedMachineId = id,
            assignedSlotIndex = 0,
            workerRole = WorkerRole.PRODUCER_OPERATOR
        ).takeIf { isStaffed }
    )

    private fun box(id: String, tile: TileCoordinate) = PlacedShopObject.Machine(id, "cardboard-box", tile)

    /** Picks the belt tile at [x] and then the first one, on a floor without machines. */
    private fun onBeltAt(x: Int): ChanceOracle {
        val picks = ArrayDeque(listOf(x - BELT_START))
        return chanceOracle(pick = { count -> if (count == 1) 0 else picks.removeFirstOrNull() ?: 0 }) { _, _ -> false }
    }

    private fun wheel(id: String, x: Int) =
        ShopProduct(id, "wheel", "test", state = ShopProductState.ON_BELT, tile = TileCoordinate(x, BELT_Y))

    @Test
    fun `a machine with a cat stands still and goes on where it was when the cat gets up`() {
        val rig = Rig(press("press", TileCoordinate(4, 3)))
        rig.runUntilSitting()
        val before = rig.progress("press")
        val satDownAt = rig.seconds

        assertTrue(before > 0f && rig.floor.isHalted("press"))
        rig.run(14f)
        assertEquals(before, rig.progress("press"))
        assertEquals(1, rig.all<ProductionStartedEvent>().size)

        rig.runUntil { rig.floor.sittingCatIds.isEmpty() }
        assertEquals(15f, rig.seconds - satDownAt, TOLERANCE)
        assertEquals(before + STEP, rig.progress("press"), TOLERANCE)
        rig.runUntil { rig.all<ProductionStartedEvent>().size == 2 }
        assertEquals("wheel", rig.floor.activeProducts.single().productId)
    }

    @Test
    fun `a halted machine takes nothing in and starts nothing, but what is finished leaves`() {
        val machine = PlacedShopObject.Machine("packer", "packer", TileCoordinate(4, 3))
        val finished = QueuedMachineOutput("done", "servo", faultReason = null)
        val stocked = ShopFloorSnapshot(
            listOf(machine),
            machineRecipeStates = listOf(
                MachineRecipeState("packer", mutableMapOf("wheel" to 1), outputQueue = mutableListOf(finished))
            )
        )
        val rig = Rig(listOf(machine), withSeatedCat(stocked, "packer", TileCoordinate(4, 2)))

        rig.run(5f)

        assertTrue(rig.all<ProductionStartedEvent>().isEmpty() && rig.all<MachineInputLoadedEvent>().isEmpty())
        assertEquals(listOf("done"), rig.floor.activeProducts.map { it.id })
        assertEquals(1, rig.floor.machineRecipeStateFor("packer")?.inputBuffer?.get("wheel"))
    }

    @Test
    fun `a worker keeps the part it brings to a halted machine until the cat is gone`() {
        val press = press("press", TileCoordinate(4, 3)).map {
            if (it is PlacedShopObject.Worker) it.copy(carriedProductId = "reject") else it
        }
        val reject = ShopProduct(
            id = "reject",
            productId = "wheel",
            sourceMachineId = "press",
            state = ShopProductState.CARRIED,
            carrierWorkerId = "press-operator",
            holderObjectId = "press-operator",
            reworkTargetMachineId = "press"
        )
        val held = withSeatedCat(ShopFloorSnapshot(press, products = listOf(reject)), "press", TileCoordinate(4, 2))
        val rig = Rig(press, held)

        rig.run(14f)
        assertEquals(listOf("reject"), rig.floor.activeProducts.map { it.id })
        rig.run(3f)
        assertTrue(rig.floor.activeProducts.none { it.id == "reject" })
    }

    @Test
    fun `a camera gate with a cat lets products pass and finishes its inspection later`() {
        val gate = PlacedShopObject.Machine("gate", "camera-gate", TileCoordinate(12, BELT_Y - 1), Orientation.NORTH)
        val inspected = ShopProduct(
            id = "checked",
            productId = "wheel",
            sourceMachineId = "test",
            state = ShopProductState.CARRIED,
            holderObjectId = "gate"
        )
        val inspection = QaInspectionState("gate", "checked", TileCoordinate(12, BELT_Y), progressSeconds = 0.1f)
        val snapshot = ShopFloorSnapshot(
            listOf(gate),
            products = listOf(inspected, wheel("next", 8)),
            qaInspectionStates = listOf(inspection)
        )
        val rig = Rig(listOf(gate), withSeatedCat(snapshot, "gate", TileCoordinate(12, BELT_Y - 2)))

        rig.run(14f)
        assertEquals(0.1f, rig.floor.qaInspectionStates.single().progressSeconds)
        assertEquals(listOf("next"), rig.all<ProductShippedEvent>().map { it.second.productInstanceId })
        rig.run(2f)
        assertEquals(listOf("checked"), rig.all<QaInspectionCompletedEvent>().map { it.second.productInstanceId })
    }

    @Test
    fun `products queue behind a cat on a belt and move on when it leaves`() {
        val waiting = listOf(wheel("a", 6), wheel("b", 5), wheel("c", 4))
        val rig = Rig(emptyList(), ShopFloorSnapshot(), chance = onBeltAt(10))
        rig.runUntilSitting()
        waiting.forEach(rig.floor.state::addProduct)

        rig.run(10f)

        assertEquals(TileCoordinate(10, BELT_Y), rig.cats.single().target)
        assertEquals(mapOf("a" to 9, "b" to 8, "c" to 7), rig.floor.activeProducts.associate { it.id to it.tile?.x })
        rig.run(25f)
        assertEquals(listOf("a", "b", "c"), rig.all<ProductShippedEvent>().map { it.second.productInstanceId })
    }

    @Test
    fun `a cat crosses a belt on foot and is never carried`() {
        val rig = Rig(press("press", TileCoordinate(12, 10)))

        rig.runUntilSitting()
        val seat = rig.cats.single().targetObjectId
        rig.run(40f)

        assertEquals("press", seat)
        assertTrue(rig.all<WorkerBoardedBeltEvent>().none { it.second.objectId == rig.cats.single().workerId })
    }

    @Test
    fun `a free box near by goes before any other seat and keeps the cat for 60 s`() {
        val rig = Rig(press("press", TileCoordinate(3, 2)) + box("box", TileCoordinate(10, 4)))

        rig.runUntilSitting()
        assertEquals("box", rig.cats.single().targetObjectId)
        val satDownAt = rig.seconds
        rig.runUntil(limitSeconds = 70f) { rig.floor.sittingCatIds.isEmpty() }

        assertEquals(60f, rig.seconds - satDownAt, TOLERANCE)
        assertTrue(rig.all<ProductionStartedEvent>().size > 5)
    }

    @Test
    fun `a cat that gets up from a box goes to another seat, also after a reload on the way`() {
        val placements = press("press", TileCoordinate(3, 2)) + box("box", TileCoordinate(10, 4))
        val original = Rig(placements)
        original.runUntilSitting()
        original.runUntil(limitSeconds = 70f) { original.floor.sittingCatIds.isEmpty() }
        original.run(0.5f)
        val restored = Rig(placements, reloaded(original))

        for (rig in listOf(original, restored)) {
            assertEquals("press", rig.cats.single().targetObjectId)
            rig.runUntilSitting()
            assertEquals("press", rig.cats.single().targetObjectId)
        }
        assertEquals(original.cats, restored.cats)
        assertEquals(2, original.all<VisitorReachedTargetEvent>().size)
        assertEquals(1, restored.all<VisitorReachedTargetEvent>().size)

        original.runUntil { original.floor.sittingCatIds.isEmpty() }
        original.runUntilSitting()
        assertEquals("box", original.cats.single().targetObjectId)
    }

    @Test
    fun `a cat goes back to its box when it can reach no other seat`() {
        val rig = Rig(listOf(box("box", TileCoordinate(5, 4))), hasBelt = false)
        rig.runUntilSitting()

        rig.runUntil(limitSeconds = 70f) { rig.all<VisitorReachedTargetEvent>().size == 2 }

        assertEquals("box", rig.cats.single().targetObjectId)
    }

    @Test
    fun `a box farther than 12 tiles draws no cat`() {
        val rig = Rig(press("press", TileCoordinate(3, 2)) + box("box", TileCoordinate(20, 4)))

        rig.runUntilSitting()

        assertEquals("press", rig.cats.single().targetObjectId)
    }

    @Test
    fun `a box put down while a cat walks makes it turn to the box`() {
        val rig = Rig(press("press", TileCoordinate(16, 3)))
        rig.run(2f)
        assertEquals("press", rig.cats.single().targetObjectId)

        assertTrue(rig.floor.placeObject(box("box", TileCoordinate(5, 6))))
        rig.runUntilSitting()

        assertEquals("box", rig.cats.single().targetObjectId)
    }

    @Test
    fun `a box holds one cat, and a second one holds the second`() {
        val boxes = listOf(box("box-1", TileCoordinate(5, 4)), box("box-2", TileCoordinate(7, 4)))
        val press = press("press", TileCoordinate(10, 3))
        val short = Rig(press + boxes.first(), cats = 2)
        val enough = Rig(press + boxes, cats = 2)

        listOf(short, enough).forEach { it.runUntilSitting(count = 2) }

        assertEquals(setOf<String?>("box-1", "press"), short.cats.map { it.targetObjectId }.toSet())
        assertEquals(setOf<String?>("box-1", "box-2"), enough.cats.map { it.targetObjectId }.toSet())
    }

    @Test
    fun `a cat picks another seat after each, and leaves when its visit ends`() {
        val presses = press("press-1", TileCoordinate(5, 3)) + press("press-2", TileCoordinate(10, 3))
        val rig = Rig(presses, visit = cat.copy(visitSeconds = 50f))
        val seats = List(2) {
            rig.runUntilSitting()
            val seat = rig.cats.single().targetObjectId
            rig.runUntil { rig.floor.sittingCatIds.isEmpty() }
            seat
        }
        rig.runUntil { rig.all<VisitorLeftEvent>().isNotEmpty() }

        assertEquals(listOf<String?>("press-1", "press-2"), seats)
        assertEquals(door, rig.all<VisitorLeftEvent>().single().second.tile)
        assertTrue(rig.all<VisitorLeftEvent>().single().first > 50f)
        assertTrue(!rig.floor.isHalted("press-1") && !rig.floor.isHalted("press-2"))
    }

    @Test
    fun `a cat whose seat is sold picks again`() {
        for (sold in listOf("press", "box")) {
            val near = if (sold == "box") listOf(box(sold, TileCoordinate(5, 4))) else press(sold, TileCoordinate(5, 3))
            val other = press("other", TileCoordinate(10, 3))
            val whileSitting = Rig(near + other)
            whileSitting.runUntilSitting()
            val whileWalking = Rig(near + other)
            whileWalking.run(1f)

            for (rig in listOf(whileSitting, whileWalking)) {
                assertEquals(sold, rig.cats.single().targetObjectId)
                rig.floor.sell(sold, isShiftStarted = true)
                rig.run(STEP * 2)
                assertEquals("other", rig.cats.single().targetObjectId)
            }
        }
    }

    @Test
    fun `a save under a sitting cat goes on the same way`() {
        val placements = press("press", TileCoordinate(4, 3))
        val original = Rig(placements)
        original.runUntilSitting()
        original.run(5f)
        val restored = Rig(placements, reloaded(original))

        assertTrue(restored.floor.isHalted("press"))
        listOf(original, restored).forEach { it.run(9f) }
        assertEquals(original.progress("press"), restored.progress("press"))
        listOf(original, restored).forEach { it.run(2f) }
        assertEquals(original.cats, restored.cats)
        assertTrue(!restored.floor.isHalted("press"))
    }

    @Test
    fun `a cat is drawn on the machine, which looks idle, and the operator pets it`() {
        val rig = Rig(press("press", TileCoordinate(4, 3)))
        rig.runUntilSitting()
        val floor = rig.floor
        val geometry = ShopFloorGeometry(floor)
        val press = floor.findObjectById("press") as PlacedShopObject.Machine
        val sitter = floor.findObjectById(rig.cats.single().workerId) as PlacedShopObject.Worker
        val operator = floor.findObjectById("press-operator") as PlacedShopObject.Worker

        assertNotEquals(press.position, sitter.position)
        assertEquals(geometry.renderPositionFor(press), geometry.renderPositionFor(sitter))
        assertEquals(sitter.id, ShopFloorFrameFactory(floor, geometry).capture().placedObjects.last().id)
        assertEquals(SpriteAction.SIT.id, geometry.walkers.actionOf(sitter))
        assertEquals(SpriteAction.PET.id, geometry.walkers.actionOf(operator))
        assertEquals(SpriteAction.IDLE.id, MachineActionResolver.actionFor(floor, press))

        rig.runUntil { floor.sittingCatIds.isEmpty() }
        assertEquals(SpriteAction.WORKING.id, MachineActionResolver.actionFor(floor, press))
        assertNull(floor.seatOf(sitter.id))
    }

    @Test
    fun `where a cat goes is a named pick`() {
        val picks = mutableListOf<ChanceKind>()
        val oracle = object : ChanceOracle by chanceOracle(roll = { _, _ -> false }) {
            override fun pick(kind: ChanceKind, count: Int): Int = 0.also { picks += kind }
        }

        Rig(press("press", TileCoordinate(4, 3)), chance = oracle).run(1f)

        assertEquals(setOf(ChanceKind.VISITOR_TARGET), picks.toSet())
    }

    /** The floor of [rig] as a save file gives it back. */
    private fun reloaded(rig: Rig): ShopFloorSnapshot {
        val json = FaultoryJson.instance
        return json.decodeFromString(
            ShopFloorSnapshot.serializer(),
            json.encodeToString(ShopFloorSnapshot.serializer(), rig.floor.snapshot())
        )
    }

    /** A cat that stands at [tile] and has just sat down on [machineId]. */
    private fun withSeatedCat(snapshot: ShopFloorSnapshot, machineId: String, tile: TileCoordinate) = snapshot.copy(
        placements = snapshot.placements +
            PlacedShopObject.Worker("cat-1", "cat", tile, isSpawned = true, workerRole = WorkerRole.VISITOR),
        visitors = VisitorsSnapshot(
            startedWaveIds = listOf("cats"),
            announcedWaveIds = listOf("cats"),
            visitors = listOf(
                VisitorState(
                    workerId = "cat-1",
                    kindId = "cat",
                    waveId = "cats",
                    doorId = "west",
                    phase = VisitorPhase.STAYING,
                    target = tile,
                    targetObjectId = machineId,
                    remainingSeconds = 100f,
                    sittingSeconds = 15f
                )
            )
        )
    )

    private companion object {
        const val STEP = 0.05f
        const val TOLERANCE = 0.11f
        const val BELT_START = 1
        const val BELT_Y = 8
        val door = TileCoordinate(0, 2)
    }
}
