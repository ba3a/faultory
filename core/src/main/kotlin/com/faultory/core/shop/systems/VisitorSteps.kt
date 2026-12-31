package com.faultory.core.shop.systems

import com.faultory.core.config.GameConfig
import com.faultory.core.content.WorkerProfile
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.VisitorState
import com.faultory.core.shop.pathfinding.MovementStrategyResolver

/** How every visitor looks for a way and sets off, whatever it came for. */
internal class VisitorSteps(
    private val access: VisitorAccess,
    private val roster: VisitorRoster,
    private val movementStrategyResolver: MovementStrategyResolver
) {
    fun isFreeToWalk(worker: PlacedShopObject.Worker): Boolean {
        val animation = access.animationStateFor(worker.id)
        return !animation.isBusy && animation.beltRidePhase == null
    }

    fun findPath(
        worker: PlacedShopObject.Worker,
        profile: WorkerProfile?,
        goals: Set<TileCoordinate>
    ): List<TileCoordinate>? =
        movementStrategyResolver.strategyFor(worker, profile).pathFinder.findPath(
            grid = access.grid,
            start = worker.position,
            goals = goals,
            blockedTiles = access.blockedTilesForPath(ignoreWorkerId = worker.id)
        )

    /** Lets [visitor] look for a way again only after a cooldown. */
    fun rest(visitor: VisitorState) =
        roster.put(visitor.copy(replanSeconds = GameConfig.workerReplanCooldownBaseSeconds))

    /** Sends [worker] along [path], and lets it look again after a cooldown whether there is one or not. */
    fun walk(
        visitor: VisitorState,
        worker: PlacedShopObject.Worker,
        path: List<TileCoordinate>?,
        targetWithoutPath: TileCoordinate? = null
    ) {
        val target = if (path == null) targetWithoutPath else path.lastOrNull() ?: worker.position
        rest(visitor.copy(target = target))
        if (path.isNullOrEmpty()) return
        access.updateWorker(worker.id) {
            it.followPath(path)
            it.orientation = Orientation.between(it.position, path.first()) ?: it.orientation
        }
    }
}
