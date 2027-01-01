package com.faultory.core.shop.systems

import com.faultory.core.content.FixtureProfile
import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.VisitorReachedTargetEvent
import com.faultory.core.encounters.WorkerTipsyEvent
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TipsyWorker
import com.faultory.core.shop.VisitorPhase
import com.faultory.core.shop.VisitorState
import com.faultory.core.shop.manhattanDistanceTo

/**
 * What a friend of the staff does between the door and the way out: brings a crate to a snack table
 * near by, or else to a random worker at work, and hands out beverages there. [VisitorSystem] lets it
 * go when its time is up.
 *
 * A worker is at work on its slot or post, and stays the friend's target while it keeps that job: an
 * operator who carries a product to the belt comes back. The friend waits beside the workplace.
 */
internal class FriendSystem(
    private val access: VisitorAccess,
    private val roster: VisitorRoster,
    private val schedule: WaveSchedule,
    private val steps: VisitorSteps,
    private val tipsyWorkers: TipsyWorkers,
    private val chance: ChanceOracle,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : SimulationSystem {
    private val grid get() = access.grid

    override val phase = SimulationPhase.VISITORS

    override fun step(context: SystemContext) {
        for (visitor in roster.visitors.toList()) {
            val behaviour = schedule.visitorsById[visitor.kindId]?.behaviour as? VisitorBehaviour.HandOut ?: continue
            val worker = access.findObjectById(visitor.workerId) as? PlacedShopObject.Worker ?: continue
            when (visitor.phase) {
                VisitorPhase.ARRIVING ->
                    approach(visitor, worker, context.workerProfilesById[worker.catalogId], behaviour)
                VisitorPhase.STAYING -> stayAtTable(visitor, behaviour)
                VisitorPhase.LEAVING -> Unit
            }
        }
    }

    private fun approach(
        saved: VisitorState,
        worker: PlacedShopObject.Worker,
        profile: WorkerProfile?,
        behaviour: VisitorBehaviour.HandOut
    ) {
        if (!steps.isFreeToWalk(worker)) return
        val visitor = forgetLostHost(saved, worker)
        val host = visitor.targetObjectId?.let(access::findObjectById)
        if (host != null && worker.movementPath.isEmpty() && worker.position in tilesBeside(host, worker)) {
            arrive(visitor, worker, host, behaviour)
            return
        }
        if (visitor.replanSeconds > 0f || host is PlacedShopObject.Machine && worker.movementPath.isNotEmpty()) return

        if (goTo(tablesNear(worker), visitor, worker, profile)) return
        if (host is PlacedShopObject.Worker && worker.movementPath.isNotEmpty()) {
            // Its way is still good; look for a table again after the cooldown.
            steps.rest(visitor)
            return
        }
        goToWorker(visitor, worker, host, profile)
    }

    /** Sets off to [host], or to a worker picked at random, or else to any that it can reach. */
    private fun goToWorker(
        visitor: VisitorState,
        worker: PlacedShopObject.Worker,
        host: PlacedShopObject?,
        profile: WorkerProfile?
    ) {
        val workers = workersAtWork()
        val chosen = host ?: workers.takeIf { it.isNotEmpty() }
            ?.let { it[chance.pick(ChanceKind.VISITOR_TARGET, it.size)] }
        if (goTo(listOfNotNull(chosen), visitor, worker, profile) || goTo(workers, visitor, worker, profile)) return
        steps.walk(visitor.copy(targetObjectId = null), worker, path = null)
    }

    /** A host that is sold or broken, or has lost its job, is a host no more: the friend stops and picks again. */
    private fun forgetLostHost(visitor: VisitorState, worker: PlacedShopObject.Worker): VisitorState {
        val hostId = visitor.targetObjectId ?: return visitor
        val isHost = when (val host = access.findObjectById(hostId)) {
            is PlacedShopObject.Machine -> !host.isBroken
            is PlacedShopObject.Worker -> workplaceOf(host) != null
            null -> false
        }
        if (isHost) return visitor
        access.updateWorker(worker.id) { it.followPath(emptyList()) }
        return visitor.copy(target = null, targetObjectId = null, replanSeconds = 0f).also(roster::put)
    }

    /** Sets off to the nearest reachable of [hosts]; false when there is none. */
    private fun goTo(
        hosts: List<PlacedShopObject>,
        visitor: VisitorState,
        worker: PlacedShopObject.Worker,
        profile: WorkerProfile?
    ): Boolean {
        val hostByTile = LinkedHashMap<TileCoordinate, PlacedShopObject>()
        for (host in hosts) for (tile in tilesBeside(host, worker)) hostByTile.putIfAbsent(tile, host)
        if (hostByTile.isEmpty()) return false
        val path = steps.findPath(worker, profile, hostByTile.keys) ?: return false
        val host = hostByTile.getValue(path.lastOrNull() ?: worker.position)
        steps.walk(visitor.copy(targetObjectId = host.id), worker, path)
        return true
    }

    private fun arrive(
        visitor: VisitorState,
        worker: PlacedShopObject.Worker,
        host: PlacedShopObject,
        behaviour: VisitorBehaviour.HandOut
    ) {
        val isTable = host is PlacedShopObject.Machine
        if (!isTable && host.position.manhattanDistanceTo(worker.position) > behaviour.radiusTiles) return
        roster.put(
            if (isTable) {
                visitor.copy(phase = VisitorPhase.STAYING, remainingSeconds = behaviour.tableSeconds)
            } else {
                visitor.leaving()
            }
        )
        events.publish {
            VisitorReachedTargetEvent(
                objectId = worker.id,
                kindId = visitor.kindId,
                tile = worker.position,
                levelId = it
            )
        }
        if (!isTable) {
            handOut(visitor, behaviour) { it.manhattanDistanceTo(worker.position) <= behaviour.radiusTiles }
        }
    }

    private fun stayAtTable(visitor: VisitorState, behaviour: VisitorBehaviour.HandOut) {
        val table = tables().firstOrNull { (machine, _) -> machine.id == visitor.targetObjectId }
        if (table == null) {
            roster.put(visitor.leaving())
            return
        }
        val (machine, profile) = table
        handOut(visitor, behaviour) { access.distanceBetween(machine, it) <= profile.effectRadiusTiles }
    }

    /** Guards are on duty and decline; whoever nobody hired, or is on the way out, is not offered any. */
    private fun handOut(
        visitor: VisitorState,
        behaviour: VisitorBehaviour.HandOut,
        isInReach: (TileCoordinate) -> Boolean
    ) {
        for (guest in access.placedWorkers) {
            val isGuest = steps.canTurnTo(guest) && guest.workerRole != WorkerRole.SECURITY
            if (!isGuest || !isInReach(guest.position)) continue
            val wasSober = guest.id !in tipsyWorkers
            tipsyWorkers.put(TipsyWorker(guest.id, visitor.kindId, behaviour.tipsySeconds))
            if (wasSober) {
                events.publish { WorkerTipsyEvent(objectId = guest.id, tile = guest.position, levelId = it) }
            }
        }
    }

    private fun tables() = access.fixtures<FixtureProfile.SnackTable>()

    private fun tablesNear(worker: PlacedShopObject.Worker): List<PlacedShopObject.Machine> =
        tables()
            .filter { (machine, table) -> access.distanceBetween(machine, worker.position) <= table.radiusTiles }
            .map { it.first }

    private fun workersAtWork(): List<PlacedShopObject.Worker> =
        access.placedWorkers.filter { steps.canTurnTo(it) && it.position == workplaceOf(it) }

    /** Where [worker] does its job, or null for one without a job that a friend could disturb. */
    private fun workplaceOf(worker: PlacedShopObject.Worker): TileCoordinate? =
        if (worker.workerRole == WorkerRole.SECURITY) null
        else worker.qaPostTile ?: access.assignedSlotFor(worker)?.accessTile

    /** The tiles beside [host], or beside its workplace, that [visitor] can stand on. */
    private fun tilesBeside(host: PlacedShopObject, visitor: PlacedShopObject.Worker): Set<TileCoordinate> {
        val places = when (host) {
            is PlacedShopObject.Machine -> access.occupiedTilesFor(host)
            is PlacedShopObject.Worker -> setOfNotNull(workplaceOf(host))
        }
        return places.flatMap(grid::orthogonalNeighbors).filterTo(LinkedHashSet()) {
            it !in places && it !in grid.beltTiles && it !in grid.doorTiles &&
                !access.isOccupied(it, ignoreObjectId = visitor.id)
        }
    }
}
