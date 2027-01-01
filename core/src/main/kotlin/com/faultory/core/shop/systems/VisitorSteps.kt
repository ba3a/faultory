package com.faultory.core.shop.systems

import com.faultory.core.config.GameConfig
import com.faultory.core.content.WorkerProfile
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.VisitorState
import com.faultory.core.shop.pathfinding.MovementStrategyResolver
import kotlin.math.abs

/** How every visitor looks for somebody or for a way and sets off, whatever it came for. */
internal class VisitorSteps(
    private val access: VisitorAccess,
    private val roster: VisitorRoster,
    private val movementStrategyResolver: MovementStrategyResolver,
    private val availability: WorkerAvailability<*>
) {
    /** Whether a visitor may want anything of [worker]: one whom an agent walks out is no longer there for them. */
    fun canTurnTo(worker: PlacedShopObject.Worker): Boolean = availability.isPresent(worker)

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

    /** Sends [worker] to a random free tile at most [strollTiles] away. */
    fun stroll(
        visitor: VisitorState,
        worker: PlacedShopObject.Worker,
        profile: WorkerProfile?,
        strollTiles: Int,
        chance: ChanceOracle
    ) {
        val center = worker.position
        val near = (-strollTiles..strollTiles).flatMap { x ->
            val reach = strollTiles - abs(x)
            (-reach..reach).map { y -> TileCoordinate(center.x + x, center.y + y) }
        }.filter { it != center && access.grid.isBuildable(it) }
        val places = standingTiles(near, worker).toList()
        val goal = if (places.isEmpty()) null else places[chance.pick(ChanceKind.VISITOR_TARGET, places.size)]
        walk(visitor, worker, goal?.let { findPath(worker, profile, setOf(it)) })
    }

    /** The tiles beside [covered] where [worker] can stand and keeps nobody from their work. */
    fun tilesBeside(covered: Set<TileCoordinate>, worker: PlacedShopObject.Worker): Set<TileCoordinate> =
        standingTiles(covered.flatMap(access.grid::orthogonalNeighbors).filter { it !in covered }, worker)

    /** Those of [tiles] where [worker] can stand and keeps nobody from their work. */
    fun standingTiles(
        tiles: Collection<TileCoordinate>,
        worker: PlacedShopObject.Worker
    ): Set<TileCoordinate> {
        val grid = access.grid
        val workplaces = access.placedMachines.flatMapTo(HashSet()) { machine ->
            access.slotPositionsFor(machine).map { it.accessTile }
        }
        access.placedWorkers.mapNotNullTo(workplaces) { it.qaPostTile }
        return tiles.filterTo(LinkedHashSet()) {
            it !in workplaces && it !in grid.beltTiles && it !in grid.doorTiles &&
                !access.isOccupied(it, ignoreObjectId = worker.id)
        }
    }
}
