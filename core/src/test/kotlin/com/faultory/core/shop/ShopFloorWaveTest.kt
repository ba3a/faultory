package com.faultory.core.shop

import com.faultory.core.TestAssets
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.LevelWave
import com.faultory.core.content.VisitorDefinition
import com.faultory.core.content.VisitorGroup
import com.faultory.core.content.WaveContent
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.VisitorEnteredEvent
import com.faultory.core.encounters.VisitorLeftEvent
import com.faultory.core.encounters.VisitorReachedTargetEvent
import com.faultory.core.encounters.WaveAnnouncedEvent
import com.faultory.core.encounters.WaveStartedEvent
import com.faultory.core.shop.systems.WaveSchedule
import com.faultory.core.shop.systems.chanceOracle
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Waves on the shift clock and the life of the visitors they bring. */
class ShopFloorWaveTest {
    private val content = FileSystemContentSource(TestAssets.root).load()
    private val machinesById = content.shopCatalog.machines.associateBy { it.id }

    // An operator's profile, so that only its role keeps a visitor from being put to work.
    private val profiles = content.shopCatalog.workers.associateBy { it.id }
    private val guest = VisitorDefinition(id = "guest", workerId = "anywork-1", visitSeconds = VISIT_SECONDS)

    /** What happened, with the second it happened in. */
    private class Rig(
        val floor: ShopFloor,
        private val published: List<GameEvent>,
        private val profiles: Map<String, WorkerProfile>
    ) {
        val log = mutableListOf<Pair<Float, GameEvent>>()
        private var steps = 0

        fun run(seconds: Float, isShiftStarted: Boolean = true) = repeat((seconds / STEP).toInt()) {
            val before = published.size
            floor.update(STEP, profiles, isShiftStarted)
            steps++
            published.drop(before).forEach { log += steps * STEP to it }
        }

        inline fun <reified T : GameEvent> all(): List<Pair<Float, T>> =
            log.mapNotNull { (at, event) -> (event as? T)?.let { at to it } }

        fun visitors() = floor.placedObjects.filterIsInstance<PlacedShopObject.Worker>()
            .filter { it.workerRole == WorkerRole.VISITOR }
    }

    private fun rig(
        count: Int = 1,
        floor: TileRect = TileRect(0, 0, 10, 5),
        snapshot: ShopFloorSnapshot = ShopFloorSnapshot(),
        elapsedSeconds: Float = 0f,
        kindId: String = guest.id,
        pick: (Int) -> Int = { it - 1 }
    ): Rig {
        val published = mutableListOf<GameEvent>()
        val events = ShopFloorEvents { "test" }.apply { observe { published += it } }
        val wave = LevelWave(
            id = "wave-1",
            startSeconds = 20f,
            content = WaveContent.Visitors(listOf(VisitorGroup(kindId, count, doorId = "west")))
        )
        val shopFloor = ShopFloor(
            blueprint = ShopBlueprint(
                id = "wave-test",
                qualityThresholdPercent = 65f,
                shiftLengthSeconds = 120f,
                floor = floor,
                conveyorBelts = emptyList(),
                doors = listOf(ShopDoor("west", door, Orientation.WEST))
            ),
            machineSpecsById = machinesById,
            snapshot = snapshot,
            waveSchedule = WaveSchedule(listOf(wave), mapOf(guest.id to guest), elapsedSeconds),
            random = Random(1),
            chanceOracle = chanceOracle(pick) { _, _ -> false },
            events = events
        )
        return Rig(shopFloor, published, profiles)
    }

    private fun bystander(tile: TileCoordinate, id: String = "bystander") =
        PlacedShopObject.Worker(id = id, catalogId = "anywork-1", position = tile)

    @Test
    fun `a wave is announced, starts, and its visitors enter, wait and leave`() {
        val rig = rig(count = 2)

        rig.run(60f)

        assertEquals(10f, rig.all<WaveAnnouncedEvent>().single().first, TOLERANCE)
        assertEquals(20f, rig.all<WaveStartedEvent>().single().first, TOLERANCE)
        val entered = rig.all<VisitorEnteredEvent>()
        val reached = rig.all<VisitorReachedTargetEvent>()
        val left = rig.all<VisitorLeftEvent>()
        assertEquals(20f, entered.first().first, TOLERANCE)
        assertTrue(entered[1].first > entered[0].first, "the door lets one in at a time")
        val ids = entered.map { it.second.objectId }
        assertEquals(2, ids.distinct().size)
        assertEquals(ids.toSet(), reached.map { it.second.objectId }.toSet())
        assertEquals(ids.toSet(), left.map { it.second.objectId }.toSet())
        assertEquals(listOf(2, 2, 2), listOf(entered.size, reached.size, left.size))
        assertTrue(entered.all { it.second.tile == door } && left.all { it.second.tile == door })
        assertTrue(reached.none { it.second.tile == door })
        assertEquals(2, reached.map { it.second.tile }.distinct().size, "each waits on a tile of its own")
        assertTrue(left.first().first >= 20f + VISIT_SECONDS)
        assertTrue(rig.floor.placedObjects.isEmpty())
        assertTrue(rig.floor.snapshot().visitors.visitors.isEmpty())
    }

    @Test
    fun `the wave clock stands still during prep`() {
        val rig = rig()

        rig.run(60f, isShiftStarted = false)
        assertTrue(rig.log.isEmpty())

        rig.run(9f)
        assertTrue(rig.log.isEmpty())
        rig.run(2f)
        assertIs<WaveAnnouncedEvent>(rig.log.single().second)
    }

    @Test
    fun `an unreachable target is replaced by the nearest reachable one`() {
        // A corridor: the last tile is chosen, but the bystander stands in front of it.
        val floor = TileRect(0, 2, 4, 1)
        val rig = rig(floor = floor, snapshot = ShopFloorSnapshot(listOf(bystander(TileCoordinate(2, 2)))))

        rig.run(25f)

        assertEquals(TileCoordinate(1, 2), rig.all<VisitorReachedTargetEvent>().single().second.tile)
    }

    @Test
    fun `a visitor that can go nowhere waits and leaves when its time is up`() {
        val floor = TileRect(0, 2, 4, 1)
        val rig = rig(floor = floor, snapshot = ShopFloorSnapshot(listOf(bystander(TileCoordinate(1, 2)))))

        rig.run(29f)
        assertEquals(door, rig.visitors().single().position)
        rig.run(2f)

        assertTrue(rig.all<VisitorReachedTargetEvent>().isEmpty())
        assertEquals(20f + VISIT_SECONDS, rig.all<VisitorLeftEvent>().single().first, TOLERANCE)
    }

    @Test
    fun `a visitor walks around whoever gets in its way`() {
        val rig = rig()
        rig.run(20.1f)
        val inTheWay = rig.visitors().single().movementPath.first()
        assertTrue(rig.floor.placeObject(bystander(inTheWay)))

        rig.run(9f)

        assertEquals(1, rig.all<VisitorReachedTargetEvent>().size)
    }

    @Test
    fun `a visitor whose way out stays blocked is gone in the end`() {
        val rig = rig(floor = TileRect(0, 2, 4, 1))
        rig.run(28f)
        val spot = rig.visitors().single().position
        assertEquals(TileCoordinate(3, 2), spot)
        assertTrue(rig.floor.placeObject(bystander(TileCoordinate(1, 2))))

        rig.run(30f)

        assertEquals(1, rig.all<VisitorLeftEvent>().size)
        assertTrue(rig.visitors().isEmpty())
    }

    @Test
    fun `short blocks on the way out do not add up`() {
        val rig = rig(floor = TileRect(0, 2, 4, 1))
        rig.run(20f + VISIT_SECONDS - 1f)
        val spot = rig.visitors().single().position
        assertEquals(TileCoordinate(3, 2), spot)

        for (tile in listOf(TileCoordinate(2, 2), TileCoordinate(1, 2))) {
            assertTrue(rig.floor.placeObject(bystander(tile)))
            rig.run(PATIENCE_SECONDS - 3f)
            assertEquals(1, rig.visitors().size)
            rig.floor.sell("bystander", isShiftStarted = true)
            repeat(100) { if (rig.visitors().singleOrNull()?.position != tile) rig.run(STEP) }
        }
        rig.run(10f)

        assertEquals(door, rig.all<VisitorLeftEvent>().single().second.tile)
    }

    @Test
    fun `one block of the full limit takes a visitor off the floor`() {
        val rig = rig(floor = TileRect(0, 2, 4, 1))
        rig.run(20f + VISIT_SECONDS - 1f)
        assertTrue(rig.floor.placeObject(bystander(TileCoordinate(2, 2))))

        rig.run(30f)

        val (at, left) = rig.all<VisitorLeftEvent>().single()
        assertEquals(TileCoordinate(3, 2), left.tile)
        assertEquals(20f + VISIT_SECONDS + PATIENCE_SECONDS, at, 2 * TOLERANCE)
    }

    @Test
    fun `an idle worker at the door steps aside for whoever comes in`() {
        val elsewhere = bystander(TileCoordinate(6, 4), id = "elsewhere")
        val rig = rig(snapshot = ShopFloorSnapshot(listOf(bystander(door), elsewhere)))
        rig.run(19f)
        assertEquals(door, rig.floor.findObjectById("bystander")?.position, "nobody needs the door yet")

        rig.run(3f)

        assertEquals(1, rig.all<VisitorEnteredEvent>().size)
        assertEquals(1, checkNotNull(rig.floor.findObjectById("bystander")).position.manhattanDistanceTo(door))
        assertEquals(elsewhere.position, rig.floor.findObjectById("elsewhere")?.position)
    }

    @Test
    fun `an idle worker at the door steps aside for whoever goes out`() {
        val inside = rig().apply { run(20f + VISIT_SECONDS - 1f) }.floor.snapshot()
        val atDoor = inside.copy(placements = inside.placements + bystander(door))
        val rig = rig(snapshot = atDoor, elapsedSeconds = 20f + VISIT_SECONDS - 1f)

        rig.run(9f)

        assertEquals(door, rig.all<VisitorLeftEvent>().single().second.tile)
        assertNotEquals(door, rig.floor.findObjectById("bystander")?.position)
    }

    @Test
    fun `a visitor waits outside while whoever stands at the door has nowhere to go`() {
        val inTheWay = listOf(bystander(door), bystander(TileCoordinate(1, 2), id = "neighbour"))
        val rig = rig(floor = TileRect(0, 2, 2, 1), snapshot = ShopFloorSnapshot(inTheWay))
        rig.run(25f)
        assertTrue(rig.all<VisitorEnteredEvent>().isEmpty())

        rig.floor.sell("neighbour", isShiftStarted = true)
        rig.run(2f)

        assertEquals(1, rig.all<VisitorEnteredEvent>().size)
    }

    @Test
    fun `the game plays on without a visitor that is not authored`() {
        val rig = rig(kindId = "ghost")

        rig.run(25f)

        assertEquals(1, rig.all<WaveStartedEvent>().size)
        assertTrue(rig.visitors().isEmpty() && rig.floor.snapshot().visitors.arrivals.isEmpty())
    }

    @Test
    fun `a save in the middle of a wave gives the same floor and the wave goes on to its end`() {
        val original = rig(count = 3)
        original.run(20.5f)
        val taken = original.floor.snapshot().copy(
            workerAnimationStates = emptyMap(),
            workerReplanStates = emptyMap()
        )
        assertTrue(taken.visitors.arrivals.isNotEmpty() && taken.visitors.visitors.isNotEmpty())

        val json = FaultoryJson.instance
        val decoded = json.decodeFromString(
            ShopFloorSnapshot.serializer(),
            json.encodeToString(ShopFloorSnapshot.serializer(), taken)
        )
        assertEquals(taken, decoded)
        val restored = rig(count = 3, snapshot = decoded, elapsedSeconds = 20.5f)
        assertEquals(taken, restored.floor.snapshot())

        val before = original.log.size
        original.run(40f)
        restored.run(40f)

        assertEquals(original.log.drop(before).map { it.second }, restored.log.map { it.second })
        assertEquals(3, restored.all<VisitorLeftEvent>().size)
        assertTrue(restored.floor.placedObjects.isEmpty())
    }

    @Test
    fun `a new unit never gets the id of a saved visitor`() {
        val visitor = VisitorState("worker-7", guest.id, "wave-1", "west", remainingSeconds = 1f)

        val floor = rig(snapshot = ShopFloorSnapshot(visitors = VisitorsSnapshot(visitors = listOf(visitor)))).floor

        assertNotEquals("worker-7", floor.createObjectId(PlacedShopObjectKind.WORKER))
        assertEquals("worker-9", floor.createObjectId(PlacedShopObjectKind.WORKER))
    }

    @Test
    fun `a visitor takes no orders, cannot be sold and is no staff`() {
        val press = PlacedShopObject.Machine("machine-1", "wheel-press", TileCoordinate(7, 2))
        val rig = rig(snapshot = ShopFloorSnapshot(listOf(press), cash = 10_000))
        rig.run(20.1f)
        val id = rig.visitors().single().id
        val floor = rig.floor

        assertNull(floor.saleQuote(id, isShiftStarted = true))
        assertNull(floor.sell(id, isShiftStarted = true))
        assertIs<WorkerAssignmentResult.Failure>(floor.assignWorkerToMachine(id, press.id, profiles))
        assertIs<WorkerAssignmentResult.Failure>(floor.assignWorkerToQa(id, profiles))
        assertEquals(0, floor.autoAssign(profiles))
        assertTrue(floor.idleWorkerIds().isEmpty())
        assertTrue(floor.upgradeOptionsFor(id, profiles).isEmpty())
        assertEquals(0, floor.staffing().workers)
        assertEquals(1, rig.visitors().size)
    }

    private companion object {
        const val STEP = 0.05f
        const val TOLERANCE = 0.11f
        const val VISIT_SECONDS = 10f
        const val PATIENCE_SECONDS = 10f
        val door = TileCoordinate(0, 2)
    }
}
