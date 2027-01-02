package com.faultory.core.shop.pathfinding

import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.content.WorkerRoleProfile
import com.faultory.core.shop.BeltRidePhase
import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopGrid
import com.faultory.core.shop.TileCoordinate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Locks [BeltTraversal] as the single belt authority: the search, the roamer and the boarding
 * decision must all agree with it, for every declared traversal and for every worker role. See
 * [MovementStrategy]'s KDoc for why the invariant is supposed to hold by construction — this is
 * what fails if a future traversal, or a future role, is wired into one of the three but not the
 * others.
 */
class BeltTraversalAgreementTest {

    // Belt going EAST: (5,5) → (6,5) → (7,5) → (8,5)
    private val grid = ShopGrid(
        ShopBlueprint(
            id = "belt-traversal-agreement-test",
            qualityThresholdPercent = 90f,
            shiftLengthSeconds = 60f,
            conveyorBelts = listOf(
                ConveyorBelt(
                    id = "belt-1",
                    checkpoints = listOf(TileCoordinate(5, 5), TileCoordinate(8, 5))
                )
            )
        )
    )

    private val midBeltTile = TileCoordinate(6, 5)
    private val beltEndTile = TileCoordinate(8, 5)
    private val floorBeforeBelt = TileCoordinate(4, 5)
    private val floorAfterBelt = TileCoordinate(9, 5)

    @Test
    fun `every declared traversal is classified here`() {
        // Forces a look at this file whenever a traversal is added - a silently-omitted
        // classification would otherwise leave the search, the roamer or the boarding check
        // disagreeing with it by default.
        assertEquals(5, BeltTraversal.entries.size, "a new BeltTraversal must be wired and classified here")
        assertEquals(
            setOf(BeltTraversal.ONE_TILE_RIDE, BeltTraversal.LONG_RIDE),
            BeltTraversal.entries.filter { it.ridesBelts }.toSet()
        )
        assertEquals(
            BeltTraversal.entries.toSet() - BeltTraversal.AVOID,
            BeltTraversal.entries.filter { it.walksOverBelts }.toSet()
        )
    }

    @Test
    fun `only one traversal lets a belt carry it off, and only from the floor`() {
        for (traversal in BeltTraversal.entries) {
            val isCarried = traversal == BeltTraversal.CARRIED
            assertEquals(isCarried, traversal.mayCarry(grid, floorBeforeBelt, TileCoordinate(5, 5)), "$traversal")
            val isCarriedFromSide = traversal.mayCarry(grid, TileCoordinate(6, 6), midBeltTile)
            assertEquals(isCarried, isCarriedFromSide, "$traversal from the side")
            assertFalse(traversal.mayCarry(grid, midBeltTile, beltEndTile), "$traversal along the belt")
            assertFalse(traversal.mayCarry(grid, beltEndTile, floorAfterBelt), "$traversal off the belt")
        }
    }

    @Test
    fun `the search agrees with the traversal about entering a belt`() {
        for (traversal in BeltTraversal.entries) {
            val finder = ShortestPathFinder(traversal)

            val crossing = finder.findPath(grid, floorBeforeBelt, setOf(floorAfterBelt), emptySet())
            assertTrue(crossing != null, "$traversal must find a path around or across the belt")
            assertEquals(
                traversal.walksOverBelts,
                crossing!!.any { it in grid.beltTiles },
                "$traversal: a crossing path touches a belt tile iff the traversal may stand on belts"
            )

            val midBeltGoal = finder.findPath(grid, floorBeforeBelt, setOf(midBeltTile), emptySet())
            assertEquals(
                traversal.walksOverBelts,
                midBeltGoal != null,
                "$traversal: a mid-belt tile as the sole goal is reachable iff the traversal may stand on belts"
            )
        }
    }

    @Test
    fun `the search agrees that leaving a belt is always legal`() {
        for (traversal in BeltTraversal.entries) {
            val finder = ShortestPathFinder(traversal)
            val leaving = finder.findPath(grid, midBeltTile, setOf(floorBeforeBelt), emptySet())
            assertTrue(leaving != null, "$traversal must allow leaving a belt tile it already occupies")
        }
    }

    @Test
    fun `the roamer agrees with the traversal`() {
        for (traversal in BeltTraversal.entries) {
            val roamer = StraightLineRoamer(
                pathFinder = ShortestPathFinder(traversal),
                minSteps = 1,
                maxSteps = 8,
                beltTripChance = 1f
            )

            val touchedBelt = (0 until SEED_SAMPLE).any { seed ->
                roamer.nextRoam(grid, floorBeforeBelt, emptySet(), Random(seed.toLong()))
                    .any { it in grid.beltTiles }
            }

            if (traversal.walksOverBelts) {
                assertTrue(touchedBelt, "$traversal: expected at least one seed to roam onto a belt tile")
            } else {
                assertFalse(touchedBelt, "$traversal: no seed may roam onto a belt tile")
            }
        }
    }

    private val down get() = grid.nextBeltTile(midBeltTile)

    @Test
    fun `boardsAt agrees with the traversal at a mid-belt tile, a belt end, and plain floor`() {
        for (traversal in BeltTraversal.entries) {
            assertEquals(traversal.ridesBelts, traversal.boardsAt(grid, midBeltTile, down), "$traversal at mid-belt")
            assertFalse(traversal.boardsAt(grid, beltEndTile, floorBeforeBelt), "$traversal at the belt's last tile")
            assertFalse(traversal.boardsAt(grid, floorBeforeBelt, midBeltTile), "$traversal on plain floor")
        }
    }

    @Test
    fun `phaseAfterRide agrees with the traversal at a mid-belt exit and a belt-end exit`() {
        assertEquals(BeltRidePhase.EXITING, BeltTraversal.ONE_TILE_RIDE.phaseAfterRide(grid, midBeltTile, down))
        assertEquals(BeltRidePhase.EXITING, BeltTraversal.ONE_TILE_RIDE.phaseAfterRide(grid, beltEndTile, null))

        assertEquals(BeltRidePhase.ENTERING, BeltTraversal.LONG_RIDE.phaseAfterRide(grid, midBeltTile, down))
        assertEquals(BeltRidePhase.EXITING, BeltTraversal.LONG_RIDE.phaseAfterRide(grid, beltEndTile, null))

        // Reachable despite AVOID forbidding entry: a live worker's role can change mid-ride.
        // EXITING is the recovery - see BeltTraversal.AVOID's KDoc.
        assertEquals(BeltRidePhase.EXITING, BeltTraversal.AVOID.phaseAfterRide(grid, midBeltTile, down))
        assertEquals(BeltRidePhase.EXITING, BeltTraversal.AVOID.phaseAfterRide(grid, beltEndTile, null))

        assertEquals(BeltRidePhase.EXITING, BeltTraversal.WALK_OVER.phaseAfterRide(grid, midBeltTile, down))

        // To the end and no further; the floor decides what is there.
        assertEquals(BeltRidePhase.RIDING, BeltTraversal.CARRIED.phaseAfterRide(grid, midBeltTile, null))
        assertEquals(BeltRidePhase.RIDING, BeltTraversal.CARRIED.phaseAfterRide(grid, beltEndTile, null))
    }

    @Test
    fun `every worker role resolves to a wired traversal`() {
        // null included: a worker with no role, or a role the resolver has no branch for, must
        // still land on a classified traversal rather than an accidental default.
        val expected = mapOf(
            null to BeltTraversal.ONE_TILE_RIDE,
            WorkerRole.PRODUCER_OPERATOR to BeltTraversal.ONE_TILE_RIDE,
            WorkerRole.QA to BeltTraversal.ONE_TILE_RIDE,
            WorkerRole.SECURITY to BeltTraversal.LONG_RIDE,
            WorkerRole.CLEANER to BeltTraversal.AVOID,
            WorkerRole.VISITOR to BeltTraversal.ONE_TILE_RIDE
        )
        assertEquals(
            WorkerRole.entries.toSet() + null,
            expected.keys,
            "every WorkerRole (plus null) must be classified here"
        )

        for ((role, traversal) in expected) {
            val worker = PlacedShopObject.Worker(
                id = "worker-1",
                catalogId = "catalog-1",
                position = floorBeforeBelt,
                orientation = Orientation.SOUTH,
                workerRole = role
            )
            val resolved = DefaultMovementStrategyResolver.strategyFor(worker, workerProfile = null)
            assertEquals(traversal, resolved.beltTraversal, "role=$role")
        }
    }

    @Test
    fun `a visitor treats belts as its profile says`() {
        for (traversal in BeltTraversal.entries) {
            val role = WorkerRoleProfile(WorkerRole.VISITOR, taskDurationSeconds = 0f, beltTraversal = traversal)
            val profile = WorkerProfile("cat", level = 1, hireCost = 0, walkSpeed = 1f, skin = "", listOf(role))
            val cat = PlacedShopObject.Worker("cat-1", "cat", floorBeforeBelt, workerRole = WorkerRole.VISITOR)

            assertEquals(traversal, DefaultMovementStrategyResolver.strategyFor(cat, profile).beltTraversal)
        }
    }

    @Test
    fun `every assembled strategy roams within its own traversal`() {
        val strategies = listOf(
            MovementStrategies.Worker,
            MovementStrategies.visitorStrategy(roleProfile = null),
            MovementStrategies.securityStrategy(roleProfile = null),
            MovementStrategies.cleanerStrategy(roleProfile = null)
        )

        for (strategy in strategies) {
            val roamer = strategy.roamer ?: continue
            val touchedBelt = (0 until SEED_SAMPLE).any { seed ->
                roamer.nextRoam(grid, floorBeforeBelt, emptySet(), Random(seed.toLong()))
                    .any { it in grid.beltTiles }
            }
            if (!strategy.beltTraversal.walksOverBelts) {
                assertFalse(touchedBelt, "${strategy.beltTraversal}: no seed may roam onto a belt tile")
            }
        }
    }

    @Test
    fun `AVOID forbids entering a belt but not leaving one it already occupies`() {
        val finder = ShortestPathFinder(BeltTraversal.AVOID)
        assertNull(finder.findPath(grid, floorBeforeBelt, setOf(midBeltTile), emptySet()))
        assertTrue(finder.findPath(grid, midBeltTile, setOf(floorBeforeBelt), emptySet()) != null)
    }

    private companion object {
        const val SEED_SAMPLE = 200
    }
}
