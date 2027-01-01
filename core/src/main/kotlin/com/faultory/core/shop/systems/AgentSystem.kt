package com.faultory.core.shop.systems

import com.faultory.core.content.FixtureProfile
import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.WorkerProfile
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.VisitorReachedTargetEvent
import com.faultory.core.shop.AgentErrand
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.VisitorPhase
import com.faultory.core.shop.VisitorState
import com.faultory.core.shop.manhattanDistanceTo

/**
 * What an agent does between the door and the way out: looks for a random worker near by, goes there
 * and takes them along. Now and then it checks the papers of a machine first, and a staffed
 * paperwork desk near its way holds it up once. While it finds nobody, it strolls about, and leaves
 * when that takes too long. [WorkerTaking] does the rest to the worker, and [VisitorSystem] shows the
 * agent out.
 *
 * Two agents never want the same worker or the same desk: what one has for a target is taken.
 */
internal class AgentSystem(
    private val access: VisitorAccess,
    private val roster: VisitorRoster,
    private val agents: Agents,
    private val steps: VisitorSteps,
    private val taking: WorkerTaking,
    private val chance: ChanceOracle,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : SimulationSystem {
    override val phase = SimulationPhase.VISITORS

    /** One agent in one step. */
    private class Turn(
        val agent: PlacedShopObject.Worker,
        val profile: WorkerProfile?,
        val behaviour: VisitorBehaviour.TakeAway,
        val deltaSeconds: Float
    )

    override fun step(context: SystemContext) {
        for (visitor in roster.visitors.toList()) {
            val behaviour = agents.behaviourOf(visitor) ?: continue
            val agent = access.findObjectById(visitor.workerId) as? PlacedShopObject.Worker ?: continue
            val turn = Turn(agent, context.workerProfilesById[agent.catalogId], behaviour, context.deltaSeconds)
            when (visitor.phase) {
                VisitorPhase.ARRIVING -> if (steps.isFreeToWalk(agent)) search(forgetLostTarget(visitor, agent), turn)
                VisitorPhase.STAYING -> doPaperwork(visitor, context.deltaSeconds)
                VisitorPhase.LEAVING -> Unit
            }
        }
    }

    private fun search(visitor: VisitorState, turn: Turn) {
        val isLooking = visitor.replanSeconds <= 0f
        if (isLooking && visitor.agent.errand != AgentErrand.FORMS && goToDesk(visitor, turn)) return
        if (visitor.agent.errand != null) {
            runErrand(visitor, turn)
            return
        }
        // Once, as soon as a machine is near, an agent without a worker decides whether it checks papers.
        val machines =
            if (isLooking && visitor.targetObjectId == null && !visitor.agent.hasDecidedOnPapers) machinesNear(turn)
            else emptyList()
        if (machines.isEmpty()) {
            hunt(visitor, turn)
            return
        }
        val decided = visitor.copy(agent = visitor.agent.copy(hasDecidedOnPapers = true))
        val checksPapers = chance.roll(ChanceKind.PAPER_CHECK, turn.behaviour.paperCheckChance) &&
            goTo(machines, AgentErrand.PAPERS, decided, turn)
        if (!checksPapers) hunt(decided, turn)
    }

    /** A worker who is out of reach, or a unit that is gone, is a target no more: the agent stops and looks again. */
    private fun forgetLostTarget(visitor: VisitorState, agent: PlacedShopObject.Worker): VisitorState {
        val target = visitor.targetObjectId?.let(access::findObjectById)
        val isLost = visitor.targetObjectId != null && when (target) {
            is PlacedShopObject.Worker -> !canTake(target)
            is PlacedShopObject.Machine -> visitor.agent.errand == AgentErrand.FORMS && !isStaffed(target)
            null -> true
        }
        if (!isLost) return visitor
        access.updateWorker(agent.id) { it.followPath(emptyList()) }
        return visitor.withoutTarget().also(roster::put)
    }

    private fun VisitorState.withoutTarget(): VisitorState =
        copy(target = null, targetObjectId = null, replanSeconds = 0f, agent = agent.copy(errand = null))

    // --- paperwork ---

    /** Sets off to a staffed desk near by that has not held this agent yet and holds no other one. */
    private fun goToDesk(visitor: VisitorState, turn: Turn): Boolean {
        val desks = access.fixtures<FixtureProfile.PaperworkDesk>()
            .filter { (desk, profile) -> access.distanceBetween(desk, turn.agent.position) <= profile.radiusTiles }
            .map { it.first }
            .filter { it.id !in visitor.agent.servedDeskIds && it.id !in targetsOfOthers(visitor) && isStaffed(it) }
        return goTo(desks, AgentErrand.FORMS, visitor, turn)
    }

    private fun machinesNear(turn: Turn): List<PlacedShopObject.Machine> = access.placedMachines
        .filter { access.distanceBetween(it, turn.agent.position) <= turn.behaviour.radiusTiles }

    /** Sets off to the nearest reachable of [machines]; false when there is none. */
    private fun goTo(
        machines: List<PlacedShopObject.Machine>,
        errand: AgentErrand,
        visitor: VisitorState,
        turn: Turn
    ): Boolean {
        val machineByTile = LinkedHashMap<TileCoordinate, PlacedShopObject.Machine>()
        for (machine in machines) {
            for (tile in tilesBeside(machine, turn)) machineByTile.putIfAbsent(tile, machine)
        }
        if (machineByTile.isEmpty()) return false
        val path = steps.findPath(turn.agent, turn.profile, machineByTile.keys) ?: return false
        if (path.isEmpty()) access.updateWorker(turn.agent.id) { it.followPath(path) }
        val machine = machineByTile.getValue(path.lastOrNull() ?: turn.agent.position)
        steps.walk(
            visitor.copy(targetObjectId = machine.id, agent = visitor.agent.copy(errand = errand)),
            turn.agent,
            path
        )
        return true
    }

    private fun tilesBeside(machine: PlacedShopObject.Machine, turn: Turn): Set<TileCoordinate> =
        steps.tilesBeside(access.occupiedTilesFor(machine), turn.agent)

    private fun runErrand(visitor: VisitorState, turn: Turn) {
        val errand = visitor.agent.errand ?: return
        val machine = visitor.targetObjectId?.let(access::findObjectById) as? PlacedShopObject.Machine ?: return
        if (turn.agent.movementPath.isNotEmpty()) return
        if (turn.agent.position in tilesBeside(machine, turn)) {
            startPaperwork(visitor, turn, machine, errand)
        } else if (visitor.replanSeconds <= 0f && !goTo(listOf(machine), errand, visitor, turn)) {
            roster.put(visitor.withoutTarget())
        }
    }

    /** The visit gets longer at once, so that its end cuts no paperwork off. */
    private fun startPaperwork(
        visitor: VisitorState,
        turn: Turn,
        machine: PlacedShopObject.Machine,
        errand: AgentErrand
    ) {
        val seconds = when (errand) {
            AgentErrand.PAPERS -> turn.behaviour.paperCheckSeconds
            AgentErrand.FORMS -> deskProfileOf(machine)?.formSeconds ?: 0f
        }
        val facing = access.occupiedTilesFor(machine)
            .firstNotNullOfOrNull { Orientation.between(turn.agent.position, it) }
        if (facing != null) access.updateWorker(turn.agent.id) { it.orientation = facing }
        val servedDeskIds = visitor.agent.servedDeskIds + listOf(machine.id).filter { errand == AgentErrand.FORMS }
        roster.put(
            visitor.copy(
                phase = VisitorPhase.STAYING,
                remainingSeconds = visitor.remainingSeconds + seconds,
                agent = visitor.agent.copy(errandSeconds = seconds, servedDeskIds = servedDeskIds)
            )
        )
        events.publish {
            VisitorReachedTargetEvent(
                objectId = turn.agent.id,
                kindId = visitor.kindId,
                tile = turn.agent.position,
                levelId = it
            )
        }
    }

    /** Ends early when nobody is at the desk any more, or the machine is gone. */
    private fun doPaperwork(visitor: VisitorState, deltaSeconds: Float) {
        val machine = visitor.targetObjectId?.let(access::findObjectById) as? PlacedShopObject.Machine
        val canGoOn = machine != null && (visitor.agent.errand != AgentErrand.FORMS || isStaffed(machine))
        val errandSeconds = visitor.agent.errandSeconds - deltaSeconds
        if (canGoOn && errandSeconds > 0f) {
            roster.put(visitor.copy(agent = visitor.agent.copy(errandSeconds = errandSeconds)))
            return
        }
        val done = visitor.withoutTarget()
        roster.put(done.copy(phase = VisitorPhase.ARRIVING, agent = done.agent.copy(errandSeconds = 0f)))
    }

    // --- the worker ---

    private fun hunt(visitor: VisitorState, turn: Turn) {
        val target = visitor.targetObjectId?.let(access::findObjectById) as? PlacedShopObject.Worker
        if (target != null && target.position.manhattanDistanceTo(turn.agent.position) <= 1) {
            if (steps.isFreeToWalk(target)) take(target, visitor, turn)
            return
        }
        if (visitor.replanSeconds > 0f) {
            if (target == null) wait(visitor, turn)
            return
        }
        val heading = turn.agent.movementPath.lastOrNull()
        if (target != null && heading != null && heading.manhattanDistanceTo(target.position) <= 1) {
            steps.rest(visitor)
            return
        }
        if (!goToWorker(target, visitor, turn)) wait(visitor.withoutTarget(), turn)
    }

    /** Sets off to [target], or to a worker picked at random, or else to any that it can reach. */
    private fun goToWorker(target: PlacedShopObject.Worker?, visitor: VisitorState, turn: Turn): Boolean {
        val claimed = targetsOfOthers(visitor)
        val near = access.placedWorkers.filter {
            canTake(it) && it.id !in claimed &&
                it.position.manhattanDistanceTo(turn.agent.position) <= turn.behaviour.radiusTiles
        }
        val chosen = target ?: near.takeIf { it.isNotEmpty() }
            ?.let { it[chance.pick(ChanceKind.VISITOR_TARGET, it.size)] }
            ?: return false
        return followTo(listOf(chosen), visitor, turn) || followTo(near, visitor, turn)
    }

    private fun followTo(workers: List<PlacedShopObject.Worker>, visitor: VisitorState, turn: Turn): Boolean {
        val workerByTile = LinkedHashMap<TileCoordinate, PlacedShopObject.Worker>()
        for (worker in workers) {
            for (tile in access.grid.orthogonalNeighbors(worker.position)) {
                val canStand =
                    tile !in access.grid.beltTiles && !access.isOccupied(tile, ignoreObjectId = turn.agent.id)
                if (canStand) workerByTile.putIfAbsent(tile, worker)
            }
        }
        if (workerByTile.isEmpty()) return false
        val path = steps.findPath(turn.agent, turn.profile, workerByTile.keys) ?: return false
        val worker = workerByTile.getValue(path.lastOrNull() ?: turn.agent.position)
        steps.walk(
            visitor.copy(targetObjectId = worker.id, agent = visitor.agent.copy(idleSeconds = 0f)),
            turn.agent,
            path
        )
        return true
    }

    private fun wait(visitor: VisitorState, turn: Turn) {
        val idleSeconds = visitor.agent.idleSeconds + turn.deltaSeconds
        val idle = visitor.copy(agent = visitor.agent.copy(idleSeconds = idleSeconds))
        when {
            idleSeconds >= turn.behaviour.patienceSeconds -> roster.put(idle.leaving())
            idle.replanSeconds > 0f -> roster.put(idle)
            turn.agent.movementPath.isNotEmpty() -> steps.rest(idle)
            else -> steps.stroll(idle, turn.agent, turn.profile, turn.behaviour.strollTiles, chance)
        }
    }

    private fun take(worker: PlacedShopObject.Worker, visitor: VisitorState, turn: Turn) {
        access.updateWorker(turn.agent.id) {
            it.followPath(emptyList())
            it.orientation = Orientation.between(it.position, worker.position) ?: it.orientation
        }
        taking.take(worker, turn.agent.id, turn.behaviour.absenceSeconds)
        roster.put(visitor.leaving())
    }

    /** Hired workers only. One in a costume is no person to an agent, and a guard at a desk is on duty. */
    private fun canTake(worker: PlacedShopObject.Worker): Boolean =
        steps.canTurnTo(worker) && worker.costumeId == null && !isAtDesk(worker)

    private fun isAtDesk(worker: PlacedShopObject.Worker): Boolean {
        val machine = worker.assignedMachineId?.let(access::findObjectById) as? PlacedShopObject.Machine
        return machine != null && deskProfileOf(machine) != null && access.isWorkerAtAssignedSlot(worker)
    }

    private fun isStaffed(desk: PlacedShopObject.Machine): Boolean =
        access.operatorWorkerForMachine(desk.id)?.let(access::isWorkerAtAssignedSlot) == true

    private fun deskProfileOf(machine: PlacedShopObject.Machine): FixtureProfile.PaperworkDesk? =
        access.machineSpecsById[machine.catalogId]?.fixtureProfile as? FixtureProfile.PaperworkDesk

    private fun targetsOfOthers(visitor: VisitorState): Set<String> = roster.visitors
        .filter { it.workerId != visitor.workerId && agents.behaviourOf(it) != null }
        .mapNotNullTo(HashSet()) { it.targetObjectId }
}
