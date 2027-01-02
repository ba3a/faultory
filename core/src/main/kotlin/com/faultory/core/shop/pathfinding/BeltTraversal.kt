package com.faultory.core.shop.pathfinding

import com.faultory.core.shop.BeltRidePhase
import com.faultory.core.shop.ShopGrid
import com.faultory.core.shop.TileCoordinate
import kotlinx.serialization.Serializable

/**
 * How an agent treats conveyor-belt tiles — during search, while roaming, and while the
 * simulation walks a path. This is the single belt authority: [PathFinder] asks [canOccupy] to
 * decide which tiles it may expand into, [StraightLineRoamer] asks the same question before
 * stepping onto the next tile of a straight line, and `WorkerMovementSystem` asks [boardsAt],
 * [mayCarry] and [phaseAfterRide] to decide whether and how a ride happens. All three read the one
 * [MovementStrategy.beltTraversal] value, so they cannot disagree about belts the way a
 * `pathFinder` and a separately-tracked ride policy could.
 *
 * `enum`, not a sealed interface: the module has no `kotlin-reflect` on its classpath, so a test
 * cannot enumerate a sealed hierarchy's subclasses to stay exhaustive over it — it would need a
 * hand-maintained list, which is exactly the kind of half-wiring this type exists to prevent.
 * `BeltTraversalAgreementTest` is exhaustive over [entries].
 */
@Serializable
enum class BeltTraversal(val ridesBelts: Boolean, val walksOverBelts: Boolean = ridesBelts) {
    /**
     * Stepping onto a belt entry tile commits to exactly one ride to `nextBeltTile`, then the
     * agent is free again. Used by ordinary workers.
     */
    ONE_TILE_RIDE(ridesBelts = true) {
        override fun phaseAfterRide(
            grid: ShopGrid,
            exitTile: TileCoordinate,
            nextStep: TileCoordinate?
        ): BeltRidePhase = BeltRidePhase.EXITING
    },

    /**
     * Belts are walkable like floor, in any direction. The simulation chains rides for as long
     * as the path goes downstream. Used by security, whose pursuit accepts long rides.
     */
    LONG_RIDE(ridesBelts = true) {
        override fun phaseAfterRide(
            grid: ShopGrid,
            exitTile: TileCoordinate,
            nextStep: TileCoordinate?
        ): BeltRidePhase =
            if (boardsAt(grid, exitTile, nextStep)) BeltRidePhase.ENTERING else BeltRidePhase.EXITING
    },

    /**
     * Belts are walls: excluded from the search (even as a goal — see [PathFinder]'s KDoc),
     * skipped by the roamer's straight lines, and never boarded. Used by cleaners.
     *
     * [phaseAfterRide] is still reachable despite that — a worker's role can be changed to
     * CLEANER while it is mid-ride (`PlacedObjectWrites.updateWorker`, or a `ShopFloorSnapshot`
     * seeded with a `RIDING` animation state) — and it answers `EXITING` rather than throwing.
     * Ending the ride is the recovery: [canOccupy] then keeps the agent off every belt tile, so it
     * walks away and never returns. Throwing here would turn a one-frame desync into a crash
     * inside the render loop.
     */
    AVOID(ridesBelts = false) {
        override fun phaseAfterRide(
            grid: ShopGrid,
            exitTile: TileCoordinate,
            nextStep: TileCoordinate?
        ): BeltRidePhase = BeltRidePhase.EXITING
    },

    /**
     * Belts are walkable like floor, in any direction, and never carry the agent: it can stand on a
     * belt and hold up the products. Used by cats.
     */
    WALK_OVER(ridesBelts = false, walksOverBelts = true) {
        override fun phaseAfterRide(
            grid: ShopGrid,
            exitTile: TileCoordinate,
            nextStep: TileCoordinate?
        ): BeltRidePhase = BeltRidePhase.EXITING
    },

    /**
     * Belts are walkable like floor, but one that the agent steps onto from the floor may carry it to
     * its end, where `BeltEndSystem` and `VisitorSystem` decide what becomes of it. Used by
     * protesters.
     */
    CARRIED(ridesBelts = false, walksOverBelts = true) {
        override fun mayCarry(grid: ShopGrid, from: TileCoordinate, to: TileCoordinate): Boolean =
            from !in grid.beltTiles && to in grid.beltTiles

        override fun phaseAfterRide(
            grid: ShopGrid,
            exitTile: TileCoordinate,
            nextStep: TileCoordinate?
        ): BeltRidePhase = BeltRidePhase.RIDING
    };

    /**
     * May the agent occupy [tile] at all? `Avoid` forbids *entering* a belt tile — it does not
     * forbid leaving one an agent already occupies, since [PathFinder.findPath] returns
     * immediately when `start` already satisfies a goal, and search only calls this for tiles it
     * is about to step *into*.
     */
    fun canOccupy(grid: ShopGrid, tile: TileCoordinate): Boolean =
        walksOverBelts || tile !in grid.beltTiles

    /**
     * Does arriving on [tile], with [nextStep] as the next tile of the path, start a ride? Only a
     * path that goes downstream does. A ride that the path did not ask for would carry the agent
     * away from where the search sent it, and it could not get back.
     */
    fun boardsAt(grid: ShopGrid, tile: TileCoordinate, nextStep: TileCoordinate?): Boolean =
        ridesBelts && nextStep != null && nextStep == grid.nextBeltTile(tile)

    /** May the step from [from] to [to] make a belt carry the agent off, whatever its path says? */
    open fun mayCarry(grid: ShopGrid, from: TileCoordinate, to: TileCoordinate): Boolean = false

    /** The phase to enter once a `RIDING` tile completes at [exitTile]. */
    abstract fun phaseAfterRide(
        grid: ShopGrid,
        exitTile: TileCoordinate,
        nextStep: TileCoordinate?
    ): BeltRidePhase
}
