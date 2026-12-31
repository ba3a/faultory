package com.faultory.core.shop.systems

import com.faultory.core.content.WorkerProfile
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.pathfinding.MovementStrategyResolver

/**
 * Keeps hired workers from holding a door shut: one who stands still on a door tile that a visitor
 * needs steps to the nearest free tile. No job has its place on a door, so whoever stands there is
 * free to move.
 */
internal class DoorKeeper(
    private val access: DoorAccess,
    private val movementStrategyResolver: MovementStrategyResolver
) {
    private val grid get() = access.grid

    /** Sends whoever stands idle on [door] away. Without a free tile to go to, they stay. */
    fun clear(door: TileCoordinate, workerProfilesById: Map<String, WorkerProfile>) {
        val idler = access.placedWorkers.firstOrNull { it.position == door && isIdler(it) } ?: return
        val path = movementStrategyResolver.strategyFor(idler, workerProfilesById[idler.catalogId]).pathFinder.findPath(
            grid = grid,
            start = door,
            goals = freeTiles(),
            blockedTiles = access.blockedTilesForPath(
                ignoreWorkerId = idler.id,
                ignoreCarriedProductId = idler.carriedProductId
            )
        ) ?: return
        access.updateWorker(idler.id) {
            it.followPath(path)
            it.orientation = Orientation.between(door, path.first()) ?: it.orientation
        }
    }

    private fun isIdler(worker: PlacedShopObject.Worker): Boolean {
        val animation = access.animationStateFor(worker.id)
        return !worker.isSpawned && worker.movementPath.isEmpty() &&
            !animation.isBusy && animation.beltRidePhase == null
    }

    private fun freeTiles(): Set<TileCoordinate> = buildSet {
        for (x in grid.floor.xRange) for (y in grid.floor.yRange) {
            val tile = TileCoordinate(x, y)
            if (tile !in grid.doorTiles && tile !in grid.beltTiles && !access.isOccupied(tile)) add(tile)
        }
    }
}
