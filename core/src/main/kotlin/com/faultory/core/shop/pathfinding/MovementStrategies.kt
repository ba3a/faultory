package com.faultory.core.shop.pathfinding

import com.faultory.core.content.WorkerRoleProfile

/**
 * Predefined coherent [MovementStrategy] instances.
 *
 * Each strategy is built around exactly one [BeltTraversal], carried by its [ShortestPathFinder]:
 * the roamer walks with the same finder and the simulation reads the same value through
 * [MovementStrategy.beltTraversal], so the search, the roam and the boarding decision cannot
 * disagree about belts. [securityPathFinder] / [cleanerPathFinder] are kept as long-lived
 * singletons - each holds pooled scratch buffers reused across calls (see [PathFinder]'s KDoc) -
 * so a per-worker [WorkerRoleProfile]'s roam tuning only rebuilds the cheap [StraightLineRoamer] /
 * [MovementStrategy] wrapper around them, never the path finder itself.
 */
object MovementStrategies {

    /**
     * Worker: shortest belt-aware path that allows mid-belt exits, simulation rides one tile.
     */
    val Worker: MovementStrategy = MovementStrategy(
        pathFinder = ShortestPathFinder(BeltTraversal.ONE_TILE_RIDE),
        roamer = null
    )

    private val withoutRoamer: Map<BeltTraversal, MovementStrategy> = BeltTraversal.entries.associateWith {
        if (it == Worker.beltTraversal) Worker else MovementStrategy(ShortestPathFinder(it), roamer = null)
    }

    /** Visitor: shortest path, with the belt rule of its [roleProfile] or else that of a worker. */
    fun visitorStrategy(roleProfile: WorkerRoleProfile?): MovementStrategy =
        withoutRoamer.getValue(roleProfile?.beltTraversal ?: Worker.beltTraversal)

    private val securityPathFinder = ShortestPathFinder(BeltTraversal.LONG_RIDE)
    private val cleanerPathFinder = ShortestPathFinder(BeltTraversal.AVOID)

    /**
     * Security: shortest path treating belts as plain walkable, straight-line roaming with
     * occasional belt trips, simulation chains long rides. [roleProfile]'s `roamMinSteps` /
     * `roamMaxSteps` / `beltTripChance`, when present, override the defaults below.
     */
    fun securityStrategy(roleProfile: WorkerRoleProfile?): MovementStrategy = MovementStrategy(
        pathFinder = securityPathFinder,
        roamer = StraightLineRoamer(
            pathFinder = securityPathFinder,
            minSteps = roleProfile?.roamMinSteps ?: 3,
            maxSteps = roleProfile?.roamMaxSteps ?: 10,
            beltTripChance = roleProfile?.beltTripChance ?: 0.12f
        )
    )

    /**
     * Cleaner: belt-avoiding shortest path, short straight-line roams so 90° turns happen
     * frequently between segments. [BeltTraversal.AVOID] makes belts *walls*, not just
     * un-rideable: they are excluded from the search — even as a goal — a straight-line roam
     * stops at the belt edge, and `WorkerMovementSystem` never starts a ride. `beltTripChance` is
     * read for symmetry with [securityStrategy] but is inert under [BeltTraversal.AVOID]: there is
     * no belt for a cleaner to trip to, so authoring it on the cleaner's [roleProfile] does
     * nothing.
     */
    fun cleanerStrategy(roleProfile: WorkerRoleProfile?): MovementStrategy = MovementStrategy(
        pathFinder = cleanerPathFinder,
        roamer = StraightLineRoamer(
            pathFinder = cleanerPathFinder,
            minSteps = roleProfile?.roamMinSteps ?: 1,
            maxSteps = roleProfile?.roamMaxSteps ?: 4,
            beltTripChance = roleProfile?.beltTripChance ?: 0f
        )
    )
}
