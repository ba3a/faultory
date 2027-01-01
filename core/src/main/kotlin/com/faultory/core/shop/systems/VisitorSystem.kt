package com.faultory.core.shop.systems

import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.WorkerProfile
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.VisitorLeftEvent
import com.faultory.core.encounters.VisitorReachedTargetEvent
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.VisitorPhase
import com.faultory.core.shop.VisitorState
import com.faultory.core.shop.manhattanDistanceTo

/**
 * The life of every visitor after the door: walk to a target, stay there, and leave by the nearest
 * door when its time is up. [WorkerMovementSystem] does the walking. [FriendSystem] finds the target of
 * a visitor who hands something out, [CatSystem] the seats of one that sits around, and
 * [InspectorSystem] the violations for one that inspects.
 *
 * A visitor never gets stuck for good. One that is blocked looks for a new way after a cooldown, and
 * one that does not get off its tile on the way out for [LEAVE_PATIENCE_SECONDS] is taken off the
 * floor where it stands.
 */
internal class VisitorSystem(
    private val access: VisitorAccess,
    private val roster: VisitorRoster,
    private val schedule: WaveSchedule,
    private val steps: VisitorSteps,
    private val doorKeeper: DoorKeeper,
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
                VisitorPhase.LEAVING -> leave(visitor, worker, context)
            }
        }
    }

    private fun age(visitor: VisitorState, deltaSeconds: Float): VisitorState {
        val aged = visitor.copy(
            remainingSeconds = (visitor.remainingSeconds - deltaSeconds).coerceAtLeast(0f),
            replanSeconds = (visitor.replanSeconds - deltaSeconds).coerceAtLeast(0f)
        )
        if (aged.phase == VisitorPhase.LEAVING || aged.remainingSeconds > 0f) return aged
        return aged.leaving()
    }

    private fun arrive(visitor: VisitorState, worker: PlacedShopObject.Worker, profile: WorkerProfile?) {
        val behaviour = schedule.visitorsById[visitor.kindId]?.behaviour
        if (behaviour != null && behaviour !is VisitorBehaviour.WaitNearDoor) return
        if (!steps.isFreeToWalk(worker) || worker.movementPath.isNotEmpty()) return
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

        val candidates = targetsFor(visitor, behaviour)
            .filterTo(LinkedHashSet()) { !access.isOccupied(it, ignoreObjectId = worker.id) }
        val chosen = visitor.target?.takeIf { it in candidates } ?: pickTarget(candidates)
        val path = chosen?.let {
            steps.findPath(worker, profile, setOf(it)) ?: steps.findPath(worker, profile, candidates)
        }
        steps.walk(visitor, worker, path, targetWithoutPath = chosen)
    }

    private fun leave(
        visitor: VisitorState,
        worker: PlacedShopObject.Worker,
        context: SystemContext
    ) {
        val profile = context.workerProfilesById[worker.catalogId]
        // Any time on one tile counts, since a walker sees only at the end of a step that it cannot go on.
        val blockedBefore = if (worker.position == visitor.blockedAt) visitor.blockedSeconds else 0f
        val isBusy = access.animationStateFor(worker.id).isBusy
        val blockedSeconds = blockedBefore + if (isBusy) 0f else context.deltaSeconds
        val isOut = worker.position in grid.doorTiles && steps.isFreeToWalk(worker)
        if (isOut || blockedSeconds >= LEAVE_PATIENCE_SECONDS) {
            access.removePlacedObject(worker.id)
            roster.remove(worker.id)
            visitor.escortId?.let { freeGuard(it, worker.id) }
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

        val leaving = visitor.copy(blockedSeconds = blockedSeconds, blockedAt = worker.position)
        roster.put(leaving)
        // Until it has an exit for a target, the path it walks still leads to where it wanted to stay.
        val needsPath = visitor.target == null || worker.movementPath.isEmpty()
        if (needsPath && leaving.replanSeconds <= 0f && steps.isFreeToWalk(worker)) {
            val path = steps.findPath(worker, profile, grid.doorTiles)
            // The way may end at a door that somebody stands on, or lead through one.
            val neededDoors = path?.takeLast(1) ?: grid.doorTiles
            neededDoors.forEach { doorKeeper.clear(it, context.workerProfilesById) }
            steps.walk(leaving, worker, path)
        }
    }

    private fun freeGuard(guardId: String, visitorId: String) {
        val guard = access.findObjectById(guardId) as? PlacedShopObject.Worker ?: return
        if (guard.pursuitTargetWorkerId != visitorId) return
        access.updateWorker(guardId) {
            it.pursuitTargetWorkerId = null
            it.followPath(emptyList())
        }
    }

    private fun pickTarget(candidates: Set<TileCoordinate>): TileCoordinate? =
        if (candidates.isEmpty()) null
        else candidates.elementAt(chance.pick(ChanceKind.VISITOR_TARGET, candidates.size))

    /** Where [visitor] may want to go, taken or not; empty for a kind that is no longer authored. */
    private fun targetsFor(visitor: VisitorState, behaviour: VisitorBehaviour?): List<TileCoordinate> =
        when (behaviour) {
            is VisitorBehaviour.WaitNearDoor -> tilesNearDoor(visitor, behaviour.distanceTiles)
            is VisitorBehaviour.HandOut,
            is VisitorBehaviour.SitAround,
            is VisitorBehaviour.Inspect,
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

    private companion object {
        const val LEAVE_PATIENCE_SECONDS = 10f
    }
}
