package com.faultory.core.shop

import com.faultory.core.TestAssets
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.LevelWave
import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.VisitorDefinition
import com.faultory.core.content.VisitorGroup
import com.faultory.core.content.WaveContent
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.TileDriedEvent
import com.faultory.core.encounters.TileWettedEvent
import com.faultory.core.encounters.UnitFellEvent
import com.faultory.core.encounters.ViolationWrittenUpEvent
import com.faultory.core.encounters.VisitorLeftEvent
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.screens.shopfloor.ShopFloorGeometry
import com.faultory.core.shop.systems.ChanceKind
import com.faultory.core.shop.systems.ChanceOracle
import com.faultory.core.shop.systems.WaveSchedule
import com.faultory.core.shop.systems.chanceOracle
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What an inspector writes up, whom it slows down, and how a leaky barrel keeps it busy. */
class ShopFloorInspectorTest {
    private val shopCatalog = FileSystemContentSource(TestAssets.root).load().shopCatalog
    private val profiles = shopCatalog.workers.associateBy { it.id }
    /** Every product takes longer than a test, because there is no belt to take it away. */
    private val machinesById = shopCatalog.machines
        .map { it.copy(recipe = it.recipe?.copy(durationSeconds = 1000f)) }
        .associateBy { it.id }
    private val inspector = VisitorDefinition(
        id = KIND,
        workerId = KIND,
        visitSeconds = 40f,
        behaviour = VisitorBehaviour.Inspect()
    )

    /** One inspector comes in at once at the door in the west. The floor has no belt. */
    private inner class Rig(
        placements: List<PlacedShopObject> = emptyList(),
        products: List<ShopProduct> = emptyList(),
        puddle: List<TileCoordinate> = emptyList(),
        puddleSeconds: Float = 300f,
        snapshot: ShopFloorSnapshot = ShopFloorSnapshot(
            placements = placements,
            products = products,
            wetTiles = puddle.map { WetTileSnapshot(it, puddleSeconds) }
        ),
        hasWave: Boolean = true,
        chance: ChanceOracle = chanceOracle { _, _ -> false }
    ) {
        val log = mutableListOf<Pair<Float, GameEvent>>()
        var seconds = 0f
        val floor: ShopFloor = ShopFloor(
            blueprint = ShopBlueprint(
                id = "inspector-test",
                qualityThresholdPercent = 65f,
                shiftLengthSeconds = 300f,
                floor = TileRect(0, 0, 40, 12),
                conveyorBelts = emptyList(),
                doors = listOf(ShopDoor("west", door, Orientation.WEST)),
                floorTuning = FloorTuning()
            ),
            machineSpecsById = machinesById,
            snapshot = snapshot,
            waveSchedule = WaveSchedule(
                listOf(LevelWave("audit", 0f, 0f, WaveContent.Visitors(listOf(VisitorGroup(KIND, 1, "west")))))
                    .filter { hasWave },
                mapOf(KIND to inspector)
            ),
            random = Random(1),
            chanceOracle = chance,
            events = ShopFloorEvents { "test" }.apply { observe { log += seconds to it } }
        )

        val visitor get() = floor.snapshot().visitors.visitors.single()
        val writeUps get() = all<ViolationWrittenUpEvent>()

        fun run(duration: Float) = repeat((duration / STEP).toInt()) { step() }

        fun step() {
            seconds += STEP
            floor.update(STEP, profiles)
        }

        fun runUntil(limitSeconds: Float = 60f, isDone: () -> Boolean) {
            val end = seconds + limitSeconds
            do step() while (!isDone() && seconds < end)
            assertTrue(isDone(), "not within $limitSeconds s: ${floor.snapshot().visitors}")
        }

        fun runUntilWriting() = runUntil { visitor.phase == VisitorPhase.STAYING }

        fun runUntilLeaving() = runUntil(limitSeconds = 120f) { visitor.phase == VisitorPhase.LEAVING }

        inline fun <reified T : GameEvent> all(): List<Pair<Float, T>> =
            log.mapNotNull { (at, event) -> (event as? T)?.let { at to it } }
    }

    private fun barrel(tile: TileCoordinate) = PlacedShopObject.Machine("barrel", "leaky-barrel", tile)

    private fun reject(id: String, tile: TileCoordinate) =
        ShopProduct(id, "wheel", "press", state = ShopProductState.ON_FLOOR, tile = tile)

    private fun press(tile: TileCoordinate) = listOf(
        PlacedShopObject.Machine("press", "wheel-press", tile, Orientation.NORTH),
        PlacedShopObject.Worker(
            id = "operator",
            catalogId = "anywork-1",
            position = tile + Orientation.NORTH.step(),
            assignedMachineId = "press",
            assignedSlotIndex = 0,
            workerRole = WorkerRole.PRODUCER_OPERATOR
        )
    )

    private fun bystander(tile: TileCoordinate) =
        PlacedShopObject.Worker("bystander", "target-intern", tile, orientation = Orientation.NORTH)

    private fun row(y: Int, xs: IntRange) = xs.map { TileCoordinate(it, y) }

    @Test
    fun `work within 5 tiles runs at half speed and then at full speed again`() {
        val rig = Rig(press(TileCoordinate(8, 5)), products = listOf(reject("reject", TileCoordinate(6, 4))))
        val operator = rig.floor.findObjectById("operator") as PlacedShopObject.Worker
        fun isNear() = rig.floor.snapshot().visitors.visitors.any { visitor ->
            rig.floor.findObjectById(visitor.workerId)!!.position.manhattanDistanceTo(operator.position) <= 5
        }
        fun progressInOneStep(): Float {
            val before = rig.floor.machineProductionStateFor("press")!!.progressSeconds
            rig.step()
            return rig.floor.machineProductionStateFor("press")!!.progressSeconds - before
        }

        rig.run(1f)
        assertTrue(!isNear())
        assertEquals(STEP, progressInOneStep(), 0.001f)

        rig.runUntil { isNear() }
        assertEquals(STEP / 2, progressInOneStep(), 0.001f)

        rig.runUntil { !isNear() }
        assertEquals(STEP, progressInOneStep(), 0.001f)
    }

    @Test
    fun `a puddle of several tiles gives one write-up, which makes the visit 6 s longer`() {
        val rig = Rig(puddle = row(4, 5..8) + TileCoordinate(8, 5))
        rig.run(STEP)
        val atStart = rig.visitor.remainingSeconds
        rig.runUntilWriting()
        val startedAt = rig.seconds
        assertEquals(atStart + 6f - (rig.seconds - STEP), rig.visitor.remainingSeconds, TOLERANCE)

        rig.runUntilLeaving()

        val (writtenAt, event) = rig.writeUps.single()
        assertEquals(ViolationKind.PUDDLE, event.violation)
        assertEquals(6f, writtenAt - startedAt, TOLERANCE)
        // Nothing more to write up, so it leaves before its time is up.
        assertEquals(15f, rig.seconds - writtenAt, TOLERANCE)
    }

    @Test
    fun `a puddle that grows or joins a written-up one counts as written up, until it dries`() {
        val rig = Rig(puddle = row(4, 5..6))
        rig.runUntil { rig.writeUps.size == 1 }

        rig.floor.wetFloor.mark(TileCoordinate(7, 4), 300f)
        rig.floor.wetFloor.mark(TileCoordinate(8, 4), 300f)
        rig.run(8f)
        assertEquals(1, rig.writeUps.size)

        rig.floor.wetFloor.dry(1000f)
        rig.run(STEP)
        assertTrue(rig.visitor.inspection.writtenTiles.isEmpty())
        rig.floor.wetFloor.mark(TileCoordinate(5, 4), 300f)
        rig.runUntil(limitSeconds = 20f) { rig.writeUps.size == 2 }
    }

    @Test
    fun `two puddles that touch by a corner are two violations`() {
        val rig = Rig(puddle = listOf(TileCoordinate(5, 4), TileCoordinate(6, 5)))

        rig.runUntilLeaving()

        assertEquals(2, rig.writeUps.size)
    }

    @Test
    fun `on a tidy floor the inspector leaves after 15 s`() {
        val rig = Rig(press(TileCoordinate(8, 5)))

        rig.runUntilLeaving()

        assertEquals(15f, rig.seconds, 0.5f)
        rig.runUntil { rig.all<VisitorLeftEvent>().isNotEmpty() }
    }

    @Test
    fun `products on the floor are written up once each, the nearest first`() {
        val rig = Rig(products = listOf(reject("far", TileCoordinate(12, 4)), reject("near", TileCoordinate(6, 4))))
        rig.runUntilWriting()
        assertEquals("near", rig.visitor.inspection.violation?.objectId)

        rig.runUntilLeaving()

        assertEquals(listOf("near", "far"), rig.visitor.inspection.writtenProductIds)
        assertEquals(List(2) { ViolationKind.PRODUCT }, rig.writeUps.map { it.second.violation })
    }

    @Test
    fun `a fallen worker of the player is written up once per fall, a standing one never`() {
        val rig = Rig(listOf(bystander(TileCoordinate(3, 4))))
        rig.run(4f)
        assertTrue(rig.writeUps.isEmpty())

        rig.floor.state.updateAnimation("bystander") {
            it.copy(unitPhase = UnitPhase.LYING, unitPhaseDurationSeconds = 8f)
        }
        rig.runUntil { rig.writeUps.size == 1 }

        assertEquals(ViolationKind.FALLEN_WORKER, rig.writeUps.single().second.violation)
        rig.runUntil { rig.visitor.inspection.writtenWorkerIds.isEmpty() }
        rig.runUntilLeaving()
        assertEquals(1, rig.writeUps.size)
    }

    @Test
    fun `a violation that is gone before the inspector arrives is dropped`() {
        val rig = Rig(puddle = row(4, 14..15), puddleSeconds = 3f)
        rig.run(2f)
        assertEquals(ViolationKind.PUDDLE, rig.visitor.inspection.violation?.kind)

        rig.run(2f)
        assertEquals(null, rig.visitor.inspection.violation)
        rig.runUntilLeaving()
        assertTrue(rig.writeUps.isEmpty())
    }

    @Test
    fun `a barrel is written up three times per visit, 10 s apart`() {
        val rig = Rig(listOf(barrel(TileCoordinate(6, 5))))

        rig.runUntilLeaving()

        val times = rig.writeUps.filter { it.second.violation == ViolationKind.LEAKY_BARREL }.map { it.first }
        assertEquals(3, times.size)
        assertTrue(times.zipWithNext().all { (first, second) -> second - first >= 10f - TOLERANCE }, "$times")
        assertEquals(1, rig.writeUps.count { it.second.violation == ViolationKind.PUDDLE })
    }

    @Test
    fun `the tiles around a barrel stay wet and dry after its sale`() {
        val rig = Rig(listOf(barrel(TileCoordinate(6, 5))), hasWave = false)
        val around = (5..7).flatMap { x -> (4..6).map { y -> TileCoordinate(x, y) } } - TileCoordinate(6, 5)

        rig.run(20f)
        assertEquals(around.toSet(), rig.floor.wetFloor.wetTiles.keys)
        assertEquals(around.size, rig.all<TileWettedEvent>().size)
        assertTrue(rig.all<TileDriedEvent>().isEmpty())

        rig.floor.sell("barrel", isShiftStarted = true)
        rig.run(5f)
        assertEquals(around.toSet(), rig.floor.wetFloor.wetTiles.keys)
        rig.run(2f)
        assertTrue(rig.floor.wetFloor.wetTiles.isEmpty())
        assertEquals(around.toSet(), rig.all<TileDriedEvent>().map { it.second.tile }.toSet())
    }

    @Test
    fun `walkers slip on the tiles around a barrel`() {
        val slips = chanceOracle { kind, _ -> kind == ChanceKind.WORKER_SLIP }
        val rig = Rig(listOf(barrel(TileCoordinate(6, 5))), chance = slips)

        rig.runUntil { rig.all<UnitFellEvent>().isNotEmpty() }
    }

    @Test
    fun `a save in the middle of a visit goes on the same way`() {
        val placements = listOf(barrel(TileCoordinate(6, 5)))
        val products = listOf(reject("reject", TileCoordinate(14, 4)))
        val original = Rig(placements, products)
        for (writeUps in 1..3) {
            original.runUntil { original.writeUps.size == writeUps }
            original.run(1f)
            val restored = Rig(snapshot = reloaded(original))
            val before = original.writeUps.size

            listOf(original, restored).forEach { it.run(12f) }

            assertEquals(original.visitor, restored.visitor)
            assertEquals(original.writeUps.drop(before).map { it.second }, restored.writeUps.map { it.second })
        }
    }

    @Test
    fun `an inspector is drawn writing`() {
        val rig = Rig(puddle = row(4, 5..6))
        val walkers = ShopFloorGeometry(rig.floor).walkers
        fun action() = walkers.actionOf(rig.floor.findObjectById(rig.visitor.workerId) as PlacedShopObject.Worker)
        rig.run(1f)
        assertEquals(SpriteAction.WALK.id, action())

        rig.runUntilWriting()
        assertEquals(SpriteAction.WRITE.id, action())
    }

    private fun reloaded(rig: Rig): ShopFloorSnapshot {
        val json = FaultoryJson.instance
        return json.decodeFromString(
            ShopFloorSnapshot.serializer(),
            json.encodeToString(ShopFloorSnapshot.serializer(), rig.floor.snapshot())
        )
    }

    private companion object {
        const val KIND = "safety-inspector"
        const val STEP = 0.05f
        const val TOLERANCE = 0.11f
        val door = TileCoordinate(0, 4)
    }
}
