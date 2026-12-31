package com.faultory.core.shop.systems

import com.faultory.core.config.GameConfig
import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.WorkerProfile
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.VisitorLeftEvent
import com.faultory.core.encounters.VisitorReachedTargetEvent
import com.faultory.core.shop.BeltRidePhase
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.VisitorPhase
import com.faultory.core.shop.VisitorState
import com.faultory.core.shop.manhattanDistanceTo
import com.faultory.core.shop.pathfinding.MovementStrategyResolver

/**
 * The life of every visitor after the door: walk to a target, stay there, and leave by the nearest
 * door when its time is up. [WorkerMovementSystem] does the walking.
 *
 * A visitor never gets stuck for good. One that is blocked looks for a new way after a cooldown, and
 * one that cannot get out for [LEAVE_PATIENCE_SECONDS] is taken off the floor where it stands.
 */
internal class VisitorSystem(
    private val access: VisitorAccess,
    private val roster: VisitorRoster,
    private val schedule: WaveSchedule,
    private val movementStrategyResolver: MovementStrategyResolver,
    private val chance: ChanceOracle,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : SimulationSystem {
    private val grid get() = access.grid

    override val phase = SimulationPhase.VISITORS

    override fun step(context: SystemContext) {
        for (saved in roster.visitors.toList()) {
            val worker = access.findObjectById(saved.workerId) as? PlacedShopObject.Worker
            if (worker == null) {
                roster.remove(saved.workerId)
                continue
            }
            val visitor = age(saved, context.deltaSeconds)
            roster.put(visitor)
            val profile = context.workerProfilesById[worker.catalogId]
            when (visitor.phase) {
                VisitorPhase.ARRIVING -> arrive(visitor, worker, profile)
                VisitorPhase.STAYING -> Unit
                VisitorPhase.LEAVING -> leave(visitor, worker, profile, context.deltaSeconds)
            }
        }
    }

    private fun age(visitor: VisitorState, deltaSeconds: Float): VisitorState {
        val aged = visitor.copy(
            remainingSeconds = (visitor.remainingSeconds - deltaSeconds).coerceAtLeast(0f),
            replanSeconds = (visitor.replanSeconds - deltaSeconds).coerceAtLeast(0f)
        )
        if (aged.phase == VisitorPhase.LEAVING || aged.remainingSeconds > 0f) return aged
        return aged.copy(phase = VisitorPhase.LEAVING, target = null, replanSeconds = 0f)
    }

    private fun arrive(visitor: VisitorState, worker: PlacedShopObject.Worker, profile: WorkerProfile?) {
        if (!isFreeToWalk(worker) || worker.movementPath.isNotEmpty()) return
        if (worker.position == visitor.target) {
            roster.put(visitor.copy(phase = VisitorPhase.STAYING))
            events.publish {
                VisitorReachedTargetEvent(
                    objectId = worker.id,
                    kindId = visitor.kindId,
                    tile = worker.position,
                    levelId = it
                )
            }
            return
        }
        if (visitor.replanSeconds > 0f) return

        val candidates = targetsFor(visitor)
            .filterTo(LinkedHashSet()) { !access.isOccupied(it, ignoreObjectId = worker.id) }
        val chosen = visitor.target?.takeIf { it in candidates } ?: pickTarget(candidates)
        val path = chosen?.let { findPath(worker, profile, setOf(it)) ?: findPath(worker, profile, candidates) }
        walk(visitor, worker, path, targetWithoutPath = chosen)
    }

    private fun leave(
        visitor: VisitorState,
        worker: PlacedShopObject.Worker,
        profile: WorkerProfile?,
        deltaSeconds: Float
    ) {
        val blockedSeconds = visitor.blockedSeconds + if (isHeldUp(worker, profile)) deltaSeconds else 0f
        val isOut = worker.position in grid.doorTiles && isFreeToWalk(worker)
        if (isOut || blockedSeconds >= LEAVE_PATIENCE_SECONDS) {
            access.removePlacedObject(worker.id)
            roster.remove(worker.id)
            events.publish {
                VisitorLeftEvent(
                    objectId = worker.id,
                    kindId = visitor.kindId,
                    tile = worker.position,
                    levelId = it
                )
            }
            return
        }

        val leaving = visitor.copy(blockedSeconds = blockedSeconds)
        roster.put(leaving)
        // Until it has an exit for a target, the path it walks still leads to where it wanted to stay.
        val needsPath = visitor.target == null || worker.movementPath.isEmpty()
        if (needsPath && leaving.replanSeconds <= 0f && isFreeToWalk(worker)) {
            walk(leaving, worker, findPath(worker, profile, grid.doorTiles), targetWithoutPath = null)
        }
    }

    /** Sends [worker] along [path], and lets it look again after a cooldown whether there is one or not. */
    private fun walk(
        visitor: VisitorState,
        worker: PlacedShopObject.Worker,
        path: List<TileCoordinate>?,
        targetWithoutPath: TileCoordinate?
    ) {
        val target = if (path == null) targetWithoutPath else path.lastOrNull() ?: worker.position
        roster.put(visitor.copy(target = target, replanSeconds = GameConfig.workerReplanCooldownBaseSeconds))
        if (path.isNullOrEmpty()) return
        access.updateWorker(worker.id) {
            it.followPath(path)
            it.orientation = Orientation.between(it.position, path.first()) ?: it.orientation
        }
    }

    private fun findPath(
        worker: PlacedShopObject.Worker,
        profile: WorkerProfile?,
        goals: Set<TileCoordinate>
    ): List<TileCoordinate>? =
        movementStrategyResolver.strategyFor(worker, profile).pathFinder.findPath(
            grid = grid,
            start = worker.position,
            goals = goals,
            blockedTiles = access.blockedTilesForPath(ignoreWorkerId = worker.id)
        )

    private fun pickTarget(candidates: Set<TileCoordinate>): TileCoordinate? =
        if (candidates.isEmpty()) null
        else candidates.elementAt(chance.pick(ChanceKind.VISITOR_TARGET, candidates.size))

    /** Where [visitor] may want to go, taken or not; empty for a kind that is no longer authored. */
    private fun targetsFor(visitor: VisitorState): List<TileCoordinate> =
        when (val behaviour = schedule.visitorsById[visitor.kindId]?.behaviour) {
            is VisitorBehaviour.WaitNearDoor -> tilesNearDoor(visitor, behaviour.distanceTiles)
            null -> emptyList()
        }

    private fun tilesNearDoor(visitor: VisitorState, distanceTiles: Int): List<TileCoordinate> {
        val door = grid.doors.firstOrNull { it.id == visitor.doorId }?.tile ?: return emptyList()
        val claimed = roster.visitors
            .filter { it.workerId != visitor.workerId && it.phase != VisitorPhase.LEAVING }
            .mapNotNullTo(HashSet()) { it.target }
        return (door.x - distanceTiles..door.x + distanceTiles)
            .flatMap { x -> (door.y - distanceTiles..door.y + distanceTiles).map { y -> TileCoordinate(x, y) } }
            .filter { tile ->
                door.manhattanDistanceTo(tile) <= distanceTiles && grid.isBuildable(tile) &&
                    tile !in grid.doorTiles && tile !in grid.beltTiles && tile !in claimed
            }
    }

    private fun isFreeToWalk(worker: PlacedShopObject.Worker): Boolean {
        val animation = access.animationStateFor(worker.id)
        return !animation.isBusy && animation.beltRidePhase == null
    }

    /** Standing with nowhere to go, waiting on a belt that may be full, or unable to walk at all. */
    private fun isHeldUp(worker: PlacedShopObject.Worker, profile: WorkerProfile?): Boolean {
        val animation = access.animationStateFor(worker.id)
        if (animation.isBusy) return false
        return worker.movementPath.isEmpty() || animation.beltRidePhase == BeltRidePhase.RIDING || profile == null
    }

    private companion object {
        const val LEAVE_PATIENCE_SECONDS = 10f
    }
}
