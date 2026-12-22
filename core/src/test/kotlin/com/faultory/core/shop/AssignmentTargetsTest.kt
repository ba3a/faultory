package com.faultory.core.shop

import com.faultory.core.content.FaultyProductStrategy
import com.faultory.core.content.MachineRecipe
import com.faultory.core.content.MachineShapeTile
import com.faultory.core.content.MachineSlotSpec
import com.faultory.core.content.MachineSlotType
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.content.WorkerRoleProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AssignmentTargetsTest {
    @Test
    fun `a target is listed exactly when the assign command succeeds`() {
        val workerIds = listOf("hired", "operator-only", "busy", "walled-in", "cleaner", "missing")

        for (workerId in workerIds) {
            val targets = floor().assignmentTargetsFor(workerId, profiles)

            for (machine in placements().filterIsInstance<PlacedShopObject.Machine>()) {
                val result = floor().assignWorkerToMachine(workerId, machine.id, profiles)
                assertEquals(
                    result is WorkerAssignmentResult.Success,
                    AssignmentTarget.Machine(machine.id) in targets,
                    "$workerId on ${machine.id}: $result"
                )
            }
            val floorTiles = floor().grid.floor
            for (x in floorTiles.x until floorTiles.x + floorTiles.width) {
                for (y in floorTiles.y until floorTiles.y + floorTiles.height) {
                    val tile = TileCoordinate(x, y)
                    val result = floor().assignWorkerToQa(workerId, profiles, tile)
                    assertEquals(
                        result is WorkerAssignmentResult.Success,
                        AssignmentTarget.QaPost(tile) in targets,
                        "$workerId on post $tile: $result"
                    )
                }
            }
        }
    }

    @Test
    fun `the test floor offers both kinds of target and refuses the rest`() {
        val targets = floor().assignmentTargetsFor("hired", profiles)

        assertTrue(AssignmentTarget.Machine("press") in targets)
        assertTrue(AssignmentTarget.Machine("locked-press") !in targets)
        assertTrue(AssignmentTarget.QaPost(TileCoordinate(6, 4)) in targets)
        assertTrue(AssignmentTarget.QaPost(claimedPost) !in targets, "another worker walks there")
        assertTrue(AssignmentTarget.QaPost(occupiedPost) !in targets, "another worker stands there")
        assertEquals(emptySet(), floor().assignmentTargetsFor("cleaner", profiles))
        assertEquals(emptySet(), floor().assignmentTargetsFor("busy", profiles))
    }

    @Test
    fun `assigning to qa with a post uses that post and without one the nearest`() {
        val farPost = TileCoordinate(8, 6)

        val chosen = assertIs<WorkerAssignmentResult.Success>(
            floor().assignWorkerToQa("hired", profiles, farPost)
        )
        val nearest = assertIs<WorkerAssignmentResult.Success>(floor().assignWorkerToQa("hired", profiles))

        assertEquals(farPost, chosen.worker.qaPostTile)
        assertEquals(farPost, chosen.worker.movementPath.last())
        assertEquals(TileCoordinate(5, 4), nearest.worker.qaPostTile)
    }

    @Test
    fun `an occupied, claimed or off-belt post is rejected as no qa post`() {
        for (tile in listOf(occupiedPost, claimedPost, TileCoordinate(5, 5), TileCoordinate(20, 10))) {
            val failure = assertIs<WorkerAssignmentResult.Failure>(
                floor().assignWorkerToQa("hired", profiles, tile)
            )
            assertEquals(WorkerAssignmentFailureReason.NO_QA_POST, failure.reason, "$tile")
        }
    }

    private val claimedPost = TileCoordinate(7, 4)
    private val occupiedPost = TileCoordinate(7, 6)

    private val profiles = listOf(
        WorkerProfile(
            id = "all-round", level = 1, hireCost = 60, walkSpeed = 200f, skin = "s",
            roleProfiles = listOf(
                WorkerRoleProfile(WorkerRole.PRODUCER_OPERATOR, 1f, defectChance = 0f),
                WorkerRoleProfile(
                    role = WorkerRole.QA,
                    taskDurationSeconds = 1f,
                    inspectionDurationSeconds = 1f,
                    detectionAccuracy = 0.8f,
                    faultyProductStrategy = FaultyProductStrategy.DESTROY,
                    acceptedProductIds = listOf("wheel")
                )
            )
        ),
        WorkerProfile(
            id = "operator", level = 1, hireCost = 50, walkSpeed = 200f, skin = "s",
            roleProfiles = listOf(WorkerRoleProfile(WorkerRole.PRODUCER_OPERATOR, 1f, defectChance = 0f))
        )
    ).associateBy { it.id }

    private fun press(id: String, operatorId: String) = MachineSpec(
        id = id, level = 1, type = MachineType.PRODUCER, manuality = Manuality.HUMAN_OPERATED,
        skin = "s", installCost = 1, operationDurationSeconds = 1f,
        shape = listOf(MachineShapeTile(0, 0)),
        slots = listOf(MachineSlotSpec(0, 0, Orientation.NORTH, MachineSlotType.OPERATOR)),
        minimumOperatorWorkerIds = listOf(operatorId),
        recipe = MachineRecipe(inputs = emptyList(), outputProductId = "wheel", durationSeconds = 1f, defectChance = 0f)
    )

    private fun worker(id: String, catalogId: String, x: Int, y: Int) = PlacedShopObject.Worker(
        id = id, catalogId = catalogId, position = TileCoordinate(x, y), workerRole = WorkerRole.PRODUCER_OPERATOR
    )

    private fun machine(id: String, catalogId: String, x: Int, y: Int) =
        PlacedShopObject.Machine(id, catalogId, TileCoordinate(x, y), orientation = Orientation.NORTH)

    private fun placements(): List<PlacedShopObject> = listOf(
        worker("hired", "all-round", 2, 4),
        worker("operator-only", "operator", 2, 6),
        worker("busy", "all-round", 2, 8).copy(carriedProductId = "product-1"),
        worker("walled-in", "all-round", 15, 10),
        worker("cleaner", "all-round", 2, 10).copy(isSpawned = true),
        worker("walker", "all-round", 3, 2).copy(qaPostTile = claimedPost),
        worker("stander", "all-round", occupiedPost.x, occupiedPost.y),
        machine("press", "press", 10, 10),
        // Only the all-round worker may operate it; "locked-press" admits neither test worker.
        machine("locked-press", "locked-press", 12, 10),
        machine("wall-west", "press", 14, 10),
        machine("wall-east", "press", 16, 10),
        machine("wall-north", "press", 15, 11),
        machine("wall-south", "press", 15, 9)
    )

    private fun floor() = ShopFloor(
        blueprint = ShopBlueprint(
            id = "shop", displayName = "Shop", qualityThresholdPercent = 90f, shiftLengthSeconds = 60f,
            conveyorBelts = listOf(
                ConveyorBelt("belt-1", listOf(BeltNode(5f * 40f, 5f * 40f), BeltNode(8f * 40f, 5f * 40f)))
            ),
            machineSlots = emptyList(), workerSpawnPoints = emptyList()
        ),
        machineSpecsById = listOf(press("press", "all-round"), press("locked-press", "nobody")).associateBy { it.id },
        snapshot = ShopFloorSnapshot(placements = placements())
    )
}
