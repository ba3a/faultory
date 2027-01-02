package com.faultory.core.shop

import com.faultory.core.TestAssets
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.content.WorkerRoleProfile
import com.faultory.core.shop.ShopFloorSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShopFloorBeltRideTest {

    // Blueprint with a 2-tile belt going EAST: (5,5) → (6,5)
    private fun beltBlueprint() = ShopBlueprint(
        id = "belt-ride-test",
        qualityThresholdPercent = 90f,
        shiftLengthSeconds = 60f,
        conveyorBelts = listOf(
            ConveyorBelt(
                id = "belt-1",
                checkpoints = listOf(
                    TileCoordinate(5, 5),
                    TileCoordinate(6, 5)
                )
            )
        )
    )

    // walkSpeed = 200f → tiles per second = 200/40 = 5 → one tile takes 0.2 s
    private fun workerProfile() = WorkerProfile(
        id = "test-worker",
        level = 1,
        hireCost = 0,
        walkSpeed = 200f,
        skin = "worker_test",
        roleProfiles = listOf(
            WorkerRoleProfile(
                role = WorkerRole.PRODUCER_OPERATOR,
                taskDurationSeconds = 1f,
                defectChance = 0f,
                sabotageChance = 0f
            )
        )
    )

    private fun worker(
        id: String = "worker-1",
        position: TileCoordinate,
        movementPath: List<TileCoordinate> = emptyList()
    ) = PlacedShopObject.Worker(
        id = id,
        catalogId = "test-worker",
        position = position,
        movementPath = movementPath
    )

    @Test
    fun `worker transitions to ENTERING when arriving at belt tile`() {
        val profile = workerProfile()
        val shopFloor = ShopFloor(
            blueprint = beltBlueprint(),
            machineSpecsById = emptyMap(),
            snapshot = ShopFloorSnapshot(
                placements = listOf(
                    worker(position = TileCoordinate(4, 5), movementPath = listOf(TileCoordinate(5, 5), TileCoordinate(6, 5)))
                )
            )
        )

        // One tile at walkSpeed 200/40=5 t/s → needs 0.2 s; use 0.25 s to ensure arrival
        shopFloor.update(0.25f, mapOf(profile.id to profile))

        val w = (shopFloor.findObjectById("worker-1") as PlacedShopObject.Worker)
        assertEquals(TileCoordinate(5, 5), w.position)
        assertEquals(BeltRidePhase.ENTERING, shopFloor.workerAnimationState("worker-1").beltRidePhase)
    }

    @Test
    fun `ENTERING transitions to RIDING after beltEnterDurationSeconds`() {
        val profile = workerProfile()
        val shopFloor = ShopFloor(
            blueprint = beltBlueprint(),
            machineSpecsById = emptyMap(),
            snapshot = ShopFloorSnapshot(
                placements = listOf(
                    worker(position = TileCoordinate(4, 5), movementPath = listOf(TileCoordinate(5, 5), TileCoordinate(6, 5)))
                )
            )
        )

        // Arrive at belt tile
        shopFloor.update(0.25f, mapOf(profile.id to profile))
        assertEquals(BeltRidePhase.ENTERING, shopFloor.workerAnimationState("worker-1").beltRidePhase)

        // Wait for ENTERING duration
        shopFloor.update(FloorTuning().beltEnterDurationSeconds, mapOf(profile.id to profile))
        assertEquals(BeltRidePhase.RIDING, shopFloor.workerAnimationState("worker-1").beltRidePhase)
    }

    @Test
    fun `RIDING moves worker to exit tile and transitions to EXITING`() {
        val profile = workerProfile()
        val shopFloor = ShopFloor(
            blueprint = beltBlueprint(),
            machineSpecsById = emptyMap(),
            snapshot = ShopFloorSnapshot(
                placements = listOf(
                    worker(position = TileCoordinate(4, 5), movementPath = listOf(TileCoordinate(5, 5), TileCoordinate(6, 5)))
                )
            )
        )

        shopFloor.update(0.25f, mapOf(profile.id to profile))                          // arrive at belt
        shopFloor.update(FloorTuning().beltEnterDurationSeconds, mapOf(profile.id to profile))  // ENTERING → RIDING
        shopFloor.update(FloorTuning().beltRideDurationSeconds, mapOf(profile.id to profile))   // RIDING → EXITING

        val w = (shopFloor.findObjectById("worker-1") as PlacedShopObject.Worker)
        assertEquals(TileCoordinate(6, 5), w.position)
        assertEquals(BeltRidePhase.EXITING, shopFloor.workerAnimationState("worker-1").beltRidePhase)
    }

    @Test
    fun `EXITING clears belt phase after beltExitDurationSeconds`() {
        val profile = workerProfile()
        val shopFloor = ShopFloor(
            blueprint = beltBlueprint(),
            machineSpecsById = emptyMap(),
            snapshot = ShopFloorSnapshot(
                placements = listOf(
                    worker(position = TileCoordinate(4, 5), movementPath = listOf(TileCoordinate(5, 5), TileCoordinate(6, 5)))
                )
            )
        )

        shopFloor.update(0.25f, mapOf(profile.id to profile))
        shopFloor.update(FloorTuning().beltEnterDurationSeconds, mapOf(profile.id to profile))
        shopFloor.update(FloorTuning().beltRideDurationSeconds, mapOf(profile.id to profile))
        shopFloor.update(FloorTuning().beltExitDurationSeconds, mapOf(profile.id to profile))

        val w = (shopFloor.findObjectById("worker-1") as PlacedShopObject.Worker)
        assertEquals(TileCoordinate(6, 5), w.position)
        assertNull(shopFloor.workerAnimationState("worker-1").beltRidePhase)
    }

    // Blueprint with a 3-tile belt going EAST: (5,5) → (6,5) → (7,5)
    private fun longBeltBlueprint() = ShopBlueprint(
        id = "belt-ride-test-long",
        qualityThresholdPercent = 90f,
        shiftLengthSeconds = 60f,
        conveyorBelts = listOf(
            ConveyorBelt(
                id = "belt-1",
                checkpoints = listOf(
                    TileCoordinate(5, 5),
                    TileCoordinate(7, 5)
                )
            )
        )
    )

    private fun securityProfile() = WorkerProfile(
        id = "test-security",
        level = 1,
        hireCost = 0,
        walkSpeed = 200f,
        skin = "security_test",
        roleProfiles = listOf(
            WorkerRoleProfile(
                role = WorkerRole.SECURITY,
                taskDurationSeconds = 0f,
                eyesightRadius = 5f
            )
        )
    )

    @Test
    fun `non-security worker exits after a single belt tile even on a longer belt`() {
        val profile = workerProfile()
        val shopFloor = ShopFloor(
            blueprint = longBeltBlueprint(),
            machineSpecsById = emptyMap(),
            snapshot = ShopFloorSnapshot(
                placements = listOf(
                    worker(
                        position = TileCoordinate(4, 5),
                        movementPath = listOf(TileCoordinate(5, 5), TileCoordinate(6, 5), TileCoordinate(7, 5))
                    )
                )
            )
        )

        shopFloor.update(0.25f, mapOf(profile.id to profile))                                // arrive at belt entry
        shopFloor.update(FloorTuning().beltEnterDurationSeconds, mapOf(profile.id to profile)) // ENTERING → RIDING
        shopFloor.update(FloorTuning().beltRideDurationSeconds, mapOf(profile.id to profile))  // RIDING → EXITING

        val w = (shopFloor.findObjectById("worker-1") as PlacedShopObject.Worker)
        assertEquals(TileCoordinate(6, 5), w.position)
        assertEquals(
            BeltRidePhase.EXITING,
            shopFloor.workerAnimationState("worker-1").beltRidePhase,
            "non-security worker rides exactly one tile then exits"
        )
    }

    @Test
    fun `security worker chains rides into a long belt ride`() {
        val profile = securityProfile()
        val shopFloor = ShopFloor(
            blueprint = longBeltBlueprint(),
            machineSpecsById = emptyMap(),
            snapshot = ShopFloorSnapshot(
                placements = listOf(
                    PlacedShopObject.Worker(
                        id = "security-1",
                        catalogId = profile.id,
                        position = TileCoordinate(4, 5),
                        workerRole = WorkerRole.SECURITY,
                        movementPath = listOf(TileCoordinate(5, 5), TileCoordinate(6, 5), TileCoordinate(7, 5))
                    )
                )
            )
        )

        shopFloor.update(0.25f, mapOf(profile.id to profile))                                // arrive at belt entry (5,5)
        shopFloor.update(FloorTuning().beltEnterDurationSeconds, mapOf(profile.id to profile)) // ENTERING → RIDING
        // RIDING ends at (6,5); chain to ENTERING for next belt tile
        shopFloor.update(FloorTuning().beltRideDurationSeconds, mapOf(profile.id to profile))

        val s = (shopFloor.findObjectById("security-1") as PlacedShopObject.Worker)
        assertEquals(TileCoordinate(6, 5), s.position)
        assertEquals(
            BeltRidePhase.ENTERING,
            shopFloor.workerAnimationState("security-1").beltRidePhase,
            "security keeps riding when the exit tile continues the belt"
        )
    }

    /** Runs the guard until its path ends: it must end on the last tile of [path]. */
    private fun assertGuardArrives(position: TileCoordinate, path: List<TileCoordinate>) {
        val profile = securityProfile()
        val shopFloor = ShopFloor(
            blueprint = longBeltBlueprint(),
            machineSpecsById = emptyMap(),
            snapshot = ShopFloorSnapshot(
                placements = listOf(
                    PlacedShopObject.Worker(
                        id = "security-1",
                        catalogId = profile.id,
                        position = position,
                        workerRole = WorkerRole.SECURITY,
                        movementPath = path
                    )
                )
            )
        )
        fun guard() = shopFloor.findObjectById("security-1") as PlacedShopObject.Worker

        var steps = 0
        while (guard().position != path.last() && steps++ < 40) {
            shopFloor.update(0.05f, mapOf(profile.id to profile))
        }
        assertEquals(path.last(), guard().position)
        assertNull(shopFloor.workerAnimationState("security-1").beltRidePhase)
    }

    @Test
    fun `security walks upstream along a belt and is not carried back`() {
        assertGuardArrives(
            position = TileCoordinate(7, 5),
            path = listOf(TileCoordinate(6, 5), TileCoordinate(5, 5), TileCoordinate(4, 5))
        )
    }

    @Test
    fun `security crosses a belt and is not carried to its end`() {
        assertGuardArrives(
            position = TileCoordinate(6, 4),
            path = listOf(TileCoordinate(6, 5), TileCoordinate(6, 6))
        )
    }

    @Test
    fun `RIDING waits while exit tile is occupied`() {
        val profile = workerProfile()
        val shopFloor = ShopFloor(
            blueprint = beltBlueprint(),
            machineSpecsById = emptyMap(),
            snapshot = ShopFloorSnapshot(
                placements = listOf(
                    worker(id = "worker-1", position = TileCoordinate(4, 5), movementPath = listOf(TileCoordinate(5, 5), TileCoordinate(6, 5))),
                    // Blocker sits at the exit tile (6,5)
                    worker(id = "blocker", position = TileCoordinate(6, 5))
                )
            )
        )

        // Advance worker-1 to belt, through ENTERING, into RIDING
        shopFloor.update(0.25f, mapOf(profile.id to profile))
        shopFloor.update(FloorTuning().beltEnterDurationSeconds, mapOf(profile.id to profile))
        assertEquals(BeltRidePhase.RIDING, shopFloor.workerAnimationState("worker-1").beltRidePhase)

        // Give ample time for RIDING to complete — blocker still in the way
        shopFloor.update(FloorTuning().beltRideDurationSeconds * 2, mapOf(profile.id to profile))

        val w = (shopFloor.findObjectById("worker-1") as PlacedShopObject.Worker)
        assertEquals(
            BeltRidePhase.RIDING,
            shopFloor.workerAnimationState("worker-1").beltRidePhase,
            "should still be RIDING while exit is blocked"
        )
        assertEquals(TileCoordinate(5, 5), w.position, "should not have moved to exit tile")
    }

    @Test
    fun `an operator behind products that do not move steps off the belt and goes to the machine`() {
        val catalog = FileSystemContentSource(TestAssets.root).load().shopCatalog
        val profiles = catalog.workers.associateBy { it.id }
        val press = PlacedShopObject.Machine("press", "wheel-press", TileCoordinate(9, 8), Orientation.NORTH)
        val operator = PlacedShopObject.Worker(
            id = "operator",
            catalogId = "anywork-1",
            position = TileCoordinate(4, 5),
            movementPath = listOf(TileCoordinate(5, 5), TileCoordinate(6, 5), TileCoordinate(7, 5)),
            assignedMachineId = press.id,
            assignedSlotIndex = 0,
            workerRole = WorkerRole.PRODUCER_OPERATOR
        )
        val stuck = ShopProduct(
            "stuck", "spring", "test", state = ShopProductState.ON_BELT, tile = TileCoordinate(6, 5)
        )
        val shopFloor = ShopFloor(
            blueprint = beltBlueprint(),
            machineSpecsById = catalog.machines.associateBy { it.id },
            snapshot = ShopFloorSnapshot(placements = listOf(press, operator), products = listOf(stuck))
        )
        fun phase() = shopFloor.workerAnimationState("operator").beltRidePhase
        fun runUntil(isDone: () -> Boolean) {
            repeat(400) { if (!isDone()) shopFloor.update(0.05f, profiles) }
            assertTrue(isDone(), "${shopFloor.snapshot()}")
        }

        runUntil { phase() == BeltRidePhase.RIDING }
        runUntil { phase() == null }
        assertEquals(TileCoordinate(5, 5), shopFloor.findObjectById("operator")?.position)

        runUntil { shopFloor.machineProductionStateFor("press") != null }
        assertEquals(press.position + Orientation.NORTH.step(), shopFloor.findObjectById("operator")?.position)
    }
}
