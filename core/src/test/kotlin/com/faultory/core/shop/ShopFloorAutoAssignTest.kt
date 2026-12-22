package com.faultory.core.shop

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
import com.faultory.core.encounters.AutoAssignSkipReason
import com.faultory.core.encounters.AutoAssignSkippedEvent
import com.faultory.core.encounters.EventBus
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.WorkerAssignedEvent
import com.faultory.core.encounters.WorkerAssignmentKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShopFloorAutoAssignTest {
    private val published = mutableListOf<GameEvent>()

    @Test
    fun `one type sends the worker to the nearest machine by walking distance`() {
        val floor = floor(
            worker("worker-1", TileCoordinate(2, 8)),
            machine("far", PRESS, 20, 8),
            machine("near", PRESS, 6, 8)
        )

        assertEquals(1, floor.autoAssign(profiles))

        assertEquals("near", floor.workerById("worker-1").assignedMachineId)
        val assigned = published.filterIsInstance<WorkerAssignedEvent>().single()
        assertEquals("near", assigned.machineId)
        assertEquals(WorkerAssignmentKind.MACHINE, assigned.assignment)
        assertTrue(skipped().isEmpty())
    }

    @Test
    fun `two types leave the worker idle as ambiguous`() {
        val floor = floor(
            worker("worker-1", TileCoordinate(2, 8)),
            machine("press", PRESS, 6, 8),
            machine("coiler", COILER, 20, 8)
        )

        assertEquals(0, floor.autoAssign(profiles))

        assertNull(floor.workerById("worker-1").assignedMachineId)
        assertEquals(listOf("worker-1" to AutoAssignSkipReason.AMBIGUOUS), skipped())
    }

    @Test
    fun `no candidate leaves the worker idle with no machine`() {
        val cases = listOf(
            emptyList(),
            listOf(machine("locked", LOCKED, 6, 8)),
            listOf(machine("taken", PRESS, 6, 8), worker("busy-operator", TileCoordinate(6, 9), "taken"))
        )
        for (machines in cases) {
            published.clear()
            val floor = floor(worker("worker-1", TileCoordinate(2, 8)), *machines.toTypedArray())

            assertEquals(0, floor.autoAssign(profiles))

            assertNull(floor.workerById("worker-1").assignedMachineId, "$machines")
            assertEquals(listOf("worker-1" to AutoAssignSkipReason.NO_MACHINE), skipped(), "$machines")
        }
    }

    @Test
    fun `a type that cannot be reached does not make the choice ambiguous`() {
        val floor = floor(
            worker("worker-1", TileCoordinate(2, 8)),
            machine("press", PRESS, 20, 8),
            *walledIn("coiler", COILER, 10, 4)
        )

        assertEquals(1, floor.autoAssign(profiles))

        assertEquals("press", floor.workerById("worker-1").assignedMachineId)
    }

    @Test
    fun `an unreachable machine alone is no machine`() {
        val floor = floor(worker("worker-1", TileCoordinate(2, 8)), *walledIn("coiler", COILER, 10, 4))

        assertEquals(0, floor.autoAssign(profiles))

        assertEquals(listOf("worker-1" to AutoAssignSkipReason.NO_MACHINE), skipped())
    }

    @Test
    fun `workers take machines in hiring order without double booking`() {
        val floor = floor(
            worker("first", TileCoordinate(12, 8)),
            worker("second", TileCoordinate(13, 8)),
            worker("third", TileCoordinate(2, 2)),
            machine("west", PRESS, 4, 8),
            machine("east", PRESS, 16, 8)
        )

        assertEquals(2, floor.autoAssign(profiles))

        assertEquals("east", floor.workerById("first").assignedMachineId)
        assertEquals("west", floor.workerById("second").assignedMachineId)
        assertNull(floor.workerById("third").assignedMachineId)
        assertEquals(listOf("third" to AutoAssignSkipReason.NO_MACHINE), skipped())
    }

    @Test
    fun `qa is never assigned, neither a post nor a qa machine`() {
        val floor = floor(
            worker("worker-1", TileCoordinate(2, 4)),
            machine("bench", QA_BENCH, 12, 10)
        )

        assertEquals(0, floor.autoAssign(profiles))

        val worker = floor.workerById("worker-1")
        assertNull(worker.qaPostTile)
        assertNull(worker.assignedMachineId)
    }

    @Test
    fun `a guard takes a free camera`() {
        val floor = floor(guard("guard", TileCoordinate(2, 8)), machine("camera", CAMERA, 6, 8))

        assertEquals(1, floor.autoAssign(profiles))

        val guard = floor.workerById("guard")
        assertEquals("camera", guard.assignedMachineId)
        assertEquals(WorkerRole.SECURITY, guard.workerRole)
    }

    @Test
    fun `a guard with no free camera keeps patrolling`() {
        val patrol = listOf(TileCoordinate(3, 8), TileCoordinate(4, 8))
        val floor = floor(
            guard("guard", TileCoordinate(2, 8)).copy(movementPath = patrol),
            guard("watcher", TileCoordinate(6, 9)).copy(assignedMachineId = "camera", assignedSlotIndex = 0),
            machine("camera", CAMERA, 6, 8)
        )

        assertEquals(0, floor.autoAssign(profiles))

        assertEquals(patrol, floor.workerById("guard").movementPath)
        assertNull(floor.workerById("guard").assignedMachineId)
    }

    @Test
    fun `a worker with a job or a spawned unit is not idle and publishes nothing`() {
        val floor = floor(
            worker("carrier", TileCoordinate(2, 8)).copy(carriedProductId = "product-1"),
            worker("poster", TileCoordinate(5, 4)).copy(qaPostTile = TileCoordinate(5, 4)),
            worker("operator", TileCoordinate(6, 9), "taken"),
            worker("cleaner", TileCoordinate(2, 2)).copy(isSpawned = true),
            machine("taken", PRESS, 6, 8),
            machine("free", PRESS, 16, 8)
        )

        assertFalse(floor.hasIdleWorker())
        assertEquals(0, floor.autoAssign(profiles))
        assertTrue(published.isEmpty())
    }

    @Test
    fun `a hired worker without a job is idle`() {
        assertTrue(floor(worker("worker-1", TileCoordinate(2, 8))).hasIdleWorker())
    }

    @Test
    fun `a skip is counted by its reason`() {
        val keys = AutoAssignSkippedEvent("worker-1", AutoAssignSkipReason.AMBIGUOUS, "level")
            .also { assertEquals("worker.autoAssignSkipped", it.counterName) }
            .counterKeys("level")

        assertTrue("worker.autoAssignSkipped.__all__" in keys, "$keys")
        assertTrue("worker.autoAssignSkipped.level.reason.ambiguous" in keys, "$keys")
    }

    private fun skipped(): List<Pair<String, AutoAssignSkipReason>> =
        published.filterIsInstance<AutoAssignSkippedEvent>().map { it.objectId to it.reason }

    private fun ShopFloor.workerById(id: String) = findObjectById(id) as PlacedShopObject.Worker

    private fun worker(id: String, position: TileCoordinate, machineId: String? = null) =
        PlacedShopObject.Worker(
            id = id, catalogId = ALL_ROUND, position = position, workerRole = WorkerRole.PRODUCER_OPERATOR,
            assignedMachineId = machineId, assignedSlotIndex = machineId?.let { 0 }
        )

    private fun guard(id: String, position: TileCoordinate) = PlacedShopObject.Worker(
        id = id, catalogId = GUARD, position = position, workerRole = WorkerRole.SECURITY
    )

    private fun machine(id: String, catalogId: String, x: Int, y: Int) =
        PlacedShopObject.Machine(id, catalogId, TileCoordinate(x, y), orientation = Orientation.NORTH)

    /** A machine whose only operator slot, to its north, is enclosed by automatic machines. */
    private fun walledIn(id: String, catalogId: String, x: Int, y: Int): Array<PlacedShopObject> = arrayOf(
        machine(id, catalogId, x, y),
        machine("$id-wall-west", WALL, x - 1, y + 1),
        machine("$id-wall-east", WALL, x + 1, y + 1),
        machine("$id-wall-north", WALL, x, y + 2)
    )

    private fun floor(vararg placements: PlacedShopObject) = ShopFloor(
        blueprint = ShopBlueprint(
            id = "shop", displayName = "Shop", qualityThresholdPercent = 90f, shiftLengthSeconds = 60f,
            conveyorBelts = listOf(
                ConveyorBelt("belt-1", listOf(BeltNode(5f * 40f, 5f * 40f), BeltNode(8f * 40f, 5f * 40f)))
            ),
            machineSlots = emptyList(), workerSpawnPoints = emptyList()
        ),
        machineSpecsById = specs,
        snapshot = ShopFloorSnapshot(placements = placements.toList()),
        events = ShopFloorEvents(EventBus().also { bus -> bus.subscribe { published += it } }) { "level" }
    )

    private val specs = listOf(
        producer(PRESS, ALL_ROUND),
        producer(COILER, ALL_ROUND),
        producer(LOCKED, "nobody"),
        producer(WALL, ALL_ROUND).copy(manuality = Manuality.AUTOMATIC),
        operated(QA_BENCH, MachineType.QA, ALL_ROUND).copy(
            qaProfile = QaMachineProfile(1f, 0.8f, faultyProductStrategy = FaultyProductStrategy.DESTROY)
        ),
        operated(CAMERA, MachineType.SECURITY_CAMERA, GUARD)
    ).associateBy { it.id }

    private fun producer(id: String, operatorId: String) = operated(id, MachineType.PRODUCER, operatorId)

    private fun operated(id: String, type: MachineType, operatorId: String) = MachineSpec(
        id = id, level = 1, type = type, manuality = Manuality.HUMAN_OPERATED,
        skin = "s", installCost = 1, operationDurationSeconds = 1f,
        shape = listOf(MachineShapeTile(0, 0)),
        slots = listOf(MachineSlotSpec(0, 0, Orientation.NORTH, MachineSlotType.OPERATOR)),
        minimumOperatorWorkerIds = listOf(operatorId),
        recipe = MachineRecipe(inputs = emptyList(), outputProductId = "wheel", durationSeconds = 1f, defectChance = 0f)
            .takeIf { type == MachineType.PRODUCER }
    )

    private val profiles = listOf(
        WorkerProfile(
            id = ALL_ROUND, level = 1, hireCost = 60, walkSpeed = 200f, skin = "s",
            roleProfiles = listOf(
                WorkerRoleProfile(WorkerRole.PRODUCER_OPERATOR, 1f, defectChance = 0f),
                WorkerRoleProfile(
                    role = WorkerRole.QA, taskDurationSeconds = 1f, inspectionDurationSeconds = 1f,
                    detectionAccuracy = 0.8f, faultyProductStrategy = FaultyProductStrategy.DESTROY,
                    acceptedProductIds = listOf("wheel")
                )
            )
        ),
        WorkerProfile(
            id = GUARD, level = 1, hireCost = 60, walkSpeed = 200f, skin = "s",
            roleProfiles = listOf(WorkerRoleProfile(WorkerRole.SECURITY, 1f))
        )
    ).associateBy { it.id }

    private companion object {
        const val ALL_ROUND = "all-round"
        const val GUARD = "guard"
        const val PRESS = "press"
        const val COILER = "coiler"
        const val LOCKED = "locked"
        const val WALL = "wall"
        const val QA_BENCH = "qa-bench"
        const val CAMERA = "camera"
    }
}
