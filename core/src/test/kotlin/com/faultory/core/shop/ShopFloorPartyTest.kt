package com.faultory.core.shop

import com.faultory.core.TestAssets
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.FixtureProfile
import com.faultory.core.content.LevelWave
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.VisitorDefinition
import com.faultory.core.content.VisitorGroup
import com.faultory.core.content.WaveContent
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.PursuitAbandonedEvent
import com.faultory.core.encounters.SaboteurSpottedEvent
import com.faultory.core.encounters.SabotageStoppedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.VisitorEscortedEvent
import com.faultory.core.encounters.VisitorLeftEvent
import com.faultory.core.encounters.VisitorReachedTargetEvent
import com.faultory.core.encounters.VisitorSpottedEvent
import com.faultory.core.encounters.WorkerSoberEvent
import com.faultory.core.encounters.WorkerTipsyEvent
import com.faultory.core.shop.systems.ChanceKind
import com.faultory.core.shop.systems.ChanceOracle
import com.faultory.core.shop.systems.RandomChanceOracle
import com.faultory.core.shop.systems.WaveSchedule
import com.faultory.core.shop.systems.chanceOracle
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Friends with beverages, what they do to the workers, and who can stop them. */
class ShopFloorPartyTest {
    private val shopCatalog = FileSystemContentSource(TestAssets.root).load().shopCatalog
    private val profiles = shopCatalog.workers.associateBy { it.id }
    private val machinesById = (
        shopCatalog.machines.filterNot { it.type == MachineType.FIXTURE } +
            fixture("table", FixtureProfile.SnackTable()) +
            fixture("coffee", FixtureProfile.CoffeeMachine())
        ).associateBy { it.id }
    private val friend = VisitorDefinition(
        id = "friend",
        workerId = "anywork-2",
        visitSeconds = 60f,
        behaviour = VisitorBehaviour.HandOut(tableSeconds = TABLE_SECONDS)
    )

    private fun fixture(id: String, profile: FixtureProfile) = MachineSpec(
        id = id,
        level = 1,
        type = MachineType.FIXTURE,
        manuality = Manuality.AUTOMATIC,
        skin = id,
        installCost = 10,
        operationDurationSeconds = 1f,
        fixtureProfile = profile
    )

    /** One friend comes in at once at the door in the west; the belt runs along the far wall. */
    private inner class Rig(
        placements: List<PlacedShopObject>,
        snapshot: ShopFloorSnapshot = ShopFloorSnapshot(placements = placements),
        friends: Int = 1,
        chance: ChanceOracle = chanceOracle { _, _ -> false }
    ) {
        val published = mutableListOf<GameEvent>()
        val log = mutableListOf<Pair<Float, GameEvent>>()
        var seconds = 0f
        val floor = ShopFloor(
            blueprint = ShopBlueprint(
                id = "party-test",
                qualityThresholdPercent = 65f,
                shiftLengthSeconds = 200f,
                floor = TileRect(0, 0, 24, 9),
                conveyorBelts = listOf(
                    ConveyorBelt("belt", listOf(TileCoordinate(1, 8), TileCoordinate(23, 8)))
                ),
                doors = listOf(ShopDoor("west", door, Orientation.WEST))
            ),
            machineSpecsById = machinesById,
            snapshot = snapshot,
            waveSchedule = WaveSchedule(
                listOf(
                    LevelWave("party", 0f, 0f, WaveContent.Visitors(listOf(VisitorGroup(friend.id, friends, "west"))))
                ),
                mapOf(friend.id to friend)
            ),
            random = Random(1),
            chanceOracle = chance,
            events = ShopFloorEvents { "test" }.apply { observe { published += it } }
        )

        fun run(duration: Float) = repeat((duration / STEP).toInt()) {
            val before = published.size
            floor.update(STEP, profiles)
            seconds += STEP
            published.drop(before).forEach { log += seconds to it }
        }

        fun runUntil(limitSeconds: Float = 60f, isDone: () -> Boolean) {
            while (!isDone() && seconds < limitSeconds) run(STEP * 1.01f)
            assertTrue(isDone(), "not within $limitSeconds s: ${log.map { it.second }}")
        }

        inline fun <reified T : GameEvent> all(): List<Pair<Float, T>> =
            log.mapNotNull { (at, event) -> (event as? T)?.let { at to it } }

        fun worker(id: String) = floor.findObjectById(id) as PlacedShopObject.Worker
    }

    /** A press at [tile] and its operator beside it, already at work. */
    private fun staffedPress(number: Int, tile: TileCoordinate, catalogId: String = "target-intern") = listOf(
        PlacedShopObject.Machine("press-$number", "wheel-press", tile, Orientation.NORTH),
        PlacedShopObject.Worker(
            id = "operator-$number",
            catalogId = catalogId,
            position = tile + Orientation.NORTH.step(),
            assignedMachineId = "press-$number",
            assignedSlotIndex = 0,
            workerRole = WorkerRole.PRODUCER_OPERATOR
        )
    )

    private fun guard(tile: TileCoordinate, id: String = "guard") =
        PlacedShopObject.Worker(id, "shop-guard", tile, workerRole = WorkerRole.SECURITY)

    /** Sabotages the first batch on the floor and nothing after it. */
    private fun oneSabotage(): ChanceOracle {
        var isDone = false
        return chanceOracle { kind, _ -> (kind == ChanceKind.SABOTAGE && !isDone).also { if (it) isDone = true } }
    }

    private fun tipsyFor(seconds: Float, vararg workerIds: String) =
        workerIds.map { TipsyWorker(it, friend.id, seconds) }

    @Test
    fun `a friend goes to a worker at work, hands out and leaves, and the effect ends after 20 s`() {
        val rig = Rig(staffedPress(1, TileCoordinate(8, 3)))

        rig.run(60f)

        val (tipsyAt, tipsy) = rig.all<WorkerTipsyEvent>().single()
        assertEquals("operator-1", tipsy.objectId)
        assertEquals(1, rig.all<VisitorReachedTargetEvent>().size)
        assertEquals(tipsyAt + 20f, rig.all<WorkerSoberEvent>().single().first, TOLERANCE)
        assertEquals(door, rig.all<VisitorLeftEvent>().single().second.tile)
        assertTrue(!rig.floor.isTipsy("operator-1") && rig.floor.snapshot().tipsyWorkers.isEmpty())
    }

    @Test
    fun `a coffee machine within 3 tiles ends the effect after 5 s`() {
        val near = PlacedShopObject.Machine("coffee-1", "coffee", TileCoordinate(9, 2))
        val placements = staffedPress(1, TileCoordinate(8, 3)) + staffedPress(2, TileCoordinate(16, 3)) + near
        val tipsy = ShopFloorSnapshot(placements, tipsyWorkers = tipsyFor(20f, "operator-1", "operator-2"))
        val rig = Rig(placements, tipsy, friends = 0)

        rig.run(25f)

        val soberAt = rig.all<WorkerSoberEvent>().associate { it.second.objectId to it.first }
        assertEquals(5f, soberAt.getValue("operator-1"), TOLERANCE)
        assertEquals(20f, soberAt.getValue("operator-2"), TOLERANCE)
    }

    @Test
    fun `another drink starts the time again without a second event`() {
        val placements = staffedPress(1, TileCoordinate(8, 3))
        val rig = Rig(placements, ShopFloorSnapshot(placements, tipsyWorkers = tipsyFor(19f, "operator-1")))

        rig.runUntil { rig.all<VisitorReachedTargetEvent>().isNotEmpty() }

        assertTrue(rig.all<WorkerTipsyEvent>().isEmpty())
        assertEquals(20f, rig.floor.snapshot().tipsyWorkers.single().remainingSeconds, TOLERANCE)
    }

    @Test
    fun `a target who loses the job is replaced`() {
        val placements = staffedPress(1, TileCoordinate(12, 3)) + staffedPress(2, TileCoordinate(4, 3))
        val rig = Rig(placements)
        rig.run(1f)
        assertEquals("operator-1", rig.floor.snapshot().visitors.visitors.single().targetObjectId)

        rig.floor.sell("press-1", isShiftStarted = true)
        rig.run(15f)

        assertEquals(listOf("operator-2"), rig.all<WorkerTipsyEvent>().map { it.second.objectId })
    }

    @Test
    fun `a friend offers nothing to a worker who is walked out`() {
        // A taken guard has no role any more, but is no guest either.
        val leaving = guard(TileCoordinate(9, 3), id = "leaving").copy(workerRole = null)
        val placements = staffedPress(1, TileCoordinate(8, 2)) + leaving
        val rig = Rig(
            placements,
            ShopFloorSnapshot(
                placements = placements,
                absentWorkers = listOf(AbsentWorker(leaving, remainingSeconds = 25f, isWalkingOut = true))
            )
        )
        // Stands still beside the operator, so that the friend comes near.
        rig.floor.state.updateAnimation("leaving") {
            it.copy(unitPhase = UnitPhase.LYING, unitPhaseDurationSeconds = 100f)
        }

        rig.runUntil { rig.all<WorkerTipsyEvent>().isNotEmpty() }

        assertEquals(listOf("operator-1"), rig.all<WorkerTipsyEvent>().map { it.second.objectId })
    }

    @Test
    fun `a snack table draws a friend away from the workers`() {
        val table = PlacedShopObject.Machine("table-1", "table", TileCoordinate(3, 5))
        val bystander = PlacedShopObject.Worker("bystander", "anywork-1", TileCoordinate(5, 5))
        val placements = staffedPress(1, TileCoordinate(8, 3)) + table + bystander
        val rig = Rig(placements)

        rig.run(40f)

        assertEquals(listOf("bystander"), rig.all<WorkerTipsyEvent>().map { it.second.objectId })
        val reachedAt = rig.all<VisitorReachedTargetEvent>().single().first
        assertTrue(rig.all<VisitorLeftEvent>().single().first >= reachedAt + TABLE_SECONDS)
    }

    @Test
    fun `a snack table farther than 15 tiles draws nobody`() {
        val table = PlacedShopObject.Machine("table-1", "table", TileCoordinate(20, 5))
        val rig = Rig(staffedPress(1, TileCoordinate(2, 3)) + table)

        rig.run(30f)

        assertEquals(listOf("operator-1"), rig.all<WorkerTipsyEvent>().map { it.second.objectId })
    }

    @Test
    fun `a guard in time walks a friend to the door and is free when it is out`() {
        val rig = Rig(staffedPress(1, TileCoordinate(15, 3)) + guard(TileCoordinate(4, 2)))

        rig.runUntil { rig.all<VisitorEscortedEvent>().isNotEmpty() }
        val friendId = rig.all<VisitorSpottedEvent>().single().second.visitorObjectId
        assertEquals(friendId, rig.worker("guard").pursuitTargetWorkerId)
        rig.runUntil { rig.all<VisitorLeftEvent>().isNotEmpty() }

        assertEquals(door, rig.all<VisitorLeftEvent>().single().second.tile)
        assertNull(rig.worker("guard").pursuitTargetWorkerId)
        rig.run(20f)
        assertTrue(rig.all<WorkerTipsyEvent>().isEmpty() && rig.all<PursuitAbandonedEvent>().isEmpty())
    }

    @Test
    fun `a second guard leaves an escorted friend alone`() {
        val guards = listOf(guard(TileCoordinate(3, 2)), guard(TileCoordinate(2, 4), id = "guard-2"))
        val rig = Rig(staffedPress(1, TileCoordinate(15, 3)) + guards)

        rig.runUntil { rig.all<VisitorLeftEvent>().isNotEmpty() }

        assertEquals(1, rig.all<VisitorEscortedEvent>().size)
        assertEquals(1, rig.all<VisitorSpottedEvent>().size)
        assertTrue(rig.all<PursuitAbandonedEvent>().isEmpty())
    }

    @Test
    fun `a second guard leaves a stopped saboteur alone`() {
        val guards = listOf(guard(TileCoordinate(10, 4)), guard(TileCoordinate(10, 5), id = "guard-2"))
        val rig = Rig(staffedPress(1, TileCoordinate(8, 3)) + guards, friends = 0, chance = oneSabotage())

        rig.run(3f)

        assertEquals(1, rig.all<SabotageStoppedEvent>().size)
        assertEquals(1, rig.all<SaboteurSpottedEvent>().size)
        assertTrue(rig.all<PursuitAbandonedEvent>().isEmpty())
    }

    @Test
    fun `a guard takes the nearest of saboteur and friend, and the lower id of two as near`() {
        // The friend stands on the door, 3 tiles from the guard.
        val firstTarget = listOf(5, 6, 7).associateWith { operatorX ->
            val placements = staffedPress(1, TileCoordinate(operatorX, 1)) + guard(TileCoordinate(3, 2))
            val rig = Rig(placements, chance = oneSabotage())
            rig.run(2 * STEP)
            val friendId = rig.floor.snapshot().visitors.visitors.single().workerId
            rig.worker("guard").pursuitTargetWorkerId.takeUnless { it == friendId } ?: "friend"
        }

        assertEquals(mapOf(5 to "operator-1", 6 to "operator-1", 7 to "friend"), firstTarget)
    }

    @Test
    fun `a guard at a camera sees the whole floor`() {
        val camera = PlacedShopObject.Machine("camera-1", "security-camera", TileCoordinate(22, 4), Orientation.NORTH)
        val watcher = guard(TileCoordinate(22, 3)).copy(assignedMachineId = "camera-1", assignedSlotIndex = 0)
        val rig = Rig(staffedPress(1, TileCoordinate(12, 3)) + camera + watcher)

        rig.run(1f)

        assertEquals("guard", rig.all<VisitorSpottedEvent>().single().second.objectId)
    }

    @Test
    fun `a guard gives up on a friend who has handed out`() {
        // The friend stands beside the operator before the guard gets around the machines.
        val rig = Rig(staffedPress(1, TileCoordinate(2, 1)) + guard(TileCoordinate(3, 5)))

        rig.run(5f)

        assertEquals(1, rig.all<VisitorSpottedEvent>().size)
        assertEquals("operator-1", rig.all<WorkerTipsyEvent>().single().second.objectId)
        assertEquals(1, rig.all<PursuitAbandonedEvent>().size)
        assertTrue(rig.all<VisitorEscortedEvent>().isEmpty())
        assertNull(rig.worker("guard").pursuitTargetWorkerId)
    }

    @Test
    fun `a save in the middle of an escort goes on the same way`() {
        val placements = staffedPress(1, TileCoordinate(15, 3)) + guard(TileCoordinate(5, 2))
        val original = Rig(placements)
        original.runUntil { original.all<VisitorEscortedEvent>().isNotEmpty() }
        val json = FaultoryJson.instance
        val saved = json.decodeFromString(
            ShopFloorSnapshot.serializer(),
            json.encodeToString(ShopFloorSnapshot.serializer(), original.floor.snapshot())
        )

        val restored = Rig(placements, saved)
        restored.runUntil { restored.all<VisitorLeftEvent>().isNotEmpty() }

        assertEquals(door, restored.all<VisitorLeftEvent>().single().second.tile)
        assertNull(restored.worker("guard").pursuitTargetWorkerId)
        assertTrue(restored.all<WorkerTipsyEvent>().isEmpty())
    }

    @Test
    fun `a tipsy operator spoils 60 percent and never sabotages`() {
        val placements = staffedPress(1, TileCoordinate(8, 3), catalogId = "anywork-1")
        val faults = (1..FLOORS).map { seed ->
            val rig = Rig(
                placements,
                ShopFloorSnapshot(placements, tipsyWorkers = tipsyFor(20f, "operator-1")),
                friends = 0,
                chance = RandomChanceOracle(Random(seed))
            )
            rig.run(2 * STEP)
            rig.floor.machineProductionStates.single().faultReason
        }

        assertTrue(faults.none { it == ProductFaultReason.SABOTAGE })
        assertEquals(0.6f, faults.count { it != null } / FLOORS.toFloat(), 0.03f)
    }

    @Test
    fun `an operator without a condition rolls as always`() {
        val rolls = mutableListOf<Pair<ChanceKind, Float>>()
        val rig = Rig(
            staffedPress(1, TileCoordinate(8, 3)),
            friends = 0,
            chance = chanceOracle { kind, probability -> false.also { rolls += kind to probability } }
        )

        rig.run(2 * STEP)

        assertEquals(listOf(ChanceKind.SABOTAGE to 0.25f, ChanceKind.PRODUCTION_DEFECT to 0.5f * 0.3f), rolls)
    }

    private companion object {
        const val STEP = 0.05f
        const val TOLERANCE = 0.11f
        const val TABLE_SECONDS = 6f
        const val FLOORS = 3_000
        val door = TileCoordinate(0, 2)
    }
}
