package com.faultory.core.shop.systems

import com.faultory.core.content.MachineType
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.content.WorkerRoleProfile
import com.faultory.core.encounters.PursuitAbandonedEvent
import com.faultory.core.encounters.SaboteurSpottedEvent
import com.faultory.core.encounters.SabotageStoppedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.VisitorEscortedEvent
import com.faultory.core.encounters.VisitorSpottedEvent
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.VisitorState
import com.faultory.core.shop.manhattanDistanceTo
import com.faultory.core.shop.pathfinding.MovementStrategyResolver
import kotlin.random.Random

/**
 * Guards go after saboteurs and after friends who have not handed anything out yet, whoever is
 * nearest. A saboteur is stopped at the machine; a friend is walked to the door, and the pursuit
 * lasts until it is out. A guard with a desk goes after nobody.
 */
internal class SecuritySystem(
    private val access: SecurityAccess,
    private val movementStrategyResolver: MovementStrategyResolver,
    private val random: Random,
    private val escorts: VisitorEscorts,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : SimulationSystem {
    private val placedWorkers get() = access.placedWorkers
    private val placedSecurityWorkers get() = access.placedSecurityWorkers
    private val mutableMachineProductionStates get() = access.mutableMachineProductionStates
    private val machineSpecsById get() = access.machineSpecsById
    private val grid get() = access.grid

    override val phase = SimulationPhase.SECURITY

    /**
     * Whom the guards go after in one step, by id, and who of them has a guard already. Whoever is
     * stopped or escorted in this step stays in [pursuedIds], so no other guard sets off after them.
     */
    private class Targets(
        val byId: Map<String, PlacedShopObject.Worker>,
        val visitorsAtLarge: Map<String, VisitorState>,
        val pursuedIds: MutableSet<String>
    ) {
        fun unattended(): List<PlacedShopObject.Worker> = byId.values.filter { it.id !in pursuedIds }
    }

    override fun step(context: SystemContext) = update(context.workerProfilesById)

    fun update(workerProfilesById: Map<String, WorkerProfile>) {
        val securityWorkers = placedSecurityWorkers
        if (securityWorkers.isEmpty()) return

        val visitorsAtLarge = escorts.atLarge()
        val targetsById = (activeSaboteurs() + placedWorkers.filter { it.id in visitorsAtLarge }).associateBy { it.id }
        val pursuedIds = securityWorkers
            .mapNotNull { it.pursuitTargetWorkerId }
            .filter { it in targetsById }
            .toMutableSet()
        val targets = Targets(targetsById, visitorsAtLarge, pursuedIds)

        // Iterating a snapshot of the ids, not the live index, mirroring the QA inspection loop:
        // placedSecurityWorkers is the live list, and a worker whose role changes to or from
        // SECURITY is added to or removed from it, which would skip an entry or run off the end.
        // WorkerTaking clears the role of a guard whom an agent takes. That happens in an earlier
        // phase today, but the loop should not depend on that.
        // Records are also re-read per iteration: an earlier iteration can hand one a payload or
        // send it somewhere, and the snapshot's elements would be as current either way, so the
        // re-read exists to skip a worker that has left the floor entirely.
        val securityWorkerIds = securityWorkers.map { it.id }

        for (securityId in securityWorkerIds) {
            val current = access.findObjectById(securityId) as? PlacedShopObject.Worker ?: continue
            direct(current, targets, workerProfilesById)
        }
    }

    private fun direct(
        security: PlacedShopObject.Worker,
        targets: Targets,
        workerProfilesById: Map<String, WorkerProfile>
    ) {
        val profile = workerProfilesById[security.catalogId] ?: return
        val roleProfile = profile.profileFor(WorkerRole.SECURITY) ?: return
        when {
            staysAtDesk(security, targets) -> Unit
            security.pursuitTargetWorkerId != null -> handleSecurityPursuit(security, targets, profile)
            // At a broken camera the guard sees nobody, and waits for the repair.
            isSecurityOnDutyAtCamera(security) -> if (access.workingMachine(security.assignedMachineId) != null) {
                dispatchFromCamera(security, placedSecurityWorkers, targets, workerProfilesById)
            }
            else -> handleRoamingSecurity(security, profile, roleProfile, targets)
        }
    }

    private fun activeSaboteurs(): List<PlacedShopObject.Worker> {
        val sabotagingMachineIds = mutableMachineProductionStates
            .asSequence()
            .filter { !it.isComplete && it.faultReason == ProductFaultReason.SABOTAGE }
            .map { it.machineId }
            .toSet()
        if (sabotagingMachineIds.isEmpty()) return emptyList()
        return placedWorkers.filter { worker ->
            worker.workerRole == WorkerRole.PRODUCER_OPERATOR &&
                worker.assignedMachineId in sabotagingMachineIds &&
                access.isWorkerAtAssignedSlot(worker)
        }
    }

    /** A desk needs its guard to stay: WorkerObjectiveSystem walks them there, and nobody calls them off. */
    private fun staysAtDesk(security: PlacedShopObject.Worker, targets: Targets): Boolean {
        if (!access.operatesFixture(security)) return false
        security.pursuitTargetWorkerId?.let { abandonPursuit(security, it, targets) }
        return true
    }

    private fun isSecurityOnDutyAtCamera(security: PlacedShopObject.Worker): Boolean {
        val machineId = security.assignedMachineId ?: return false
        val machine = access.findObjectById(machineId) ?: return false
        val machineSpec = machineSpecsById[machine.catalogId] ?: return false
        if (machineSpec.type != MachineType.SECURITY_CAMERA) return false
        return access.isWorkerAtAssignedSlot(security) && security.movementPath.isEmpty()
    }

    private fun handleSecurityPursuit(
        security: PlacedShopObject.Worker,
        targets: Targets,
        workerProfile: WorkerProfile?
    ) {
        val targetId = security.pursuitTargetWorkerId ?: return
        if (escorts.isEscortedBy(targetId, security.id)) {
            val visitor = access.findObjectById(targetId) as? PlacedShopObject.Worker ?: return
            keepUpWith(visitor, security, workerProfile)
            return
        }
        val target = targets.byId[targetId]
        when {
            target == null -> abandonPursuit(security, targetId, targets)
            security.position.manhattanDistanceTo(target.position) <= 1 -> {
                val visitor = targets.visitorsAtLarge[targetId]
                if (visitor == null) {
                    stopSaboteur(security, target)
                } else {
                    beginEscort(security, target, visitor)
                }
            }
            else -> pursue(security, target, workerProfile)
        }
    }

    private fun abandonPursuit(security: PlacedShopObject.Worker, targetId: String, targets: Targets) {
        targets.pursuedIds.remove(targetId)
        access.updateWorker(security.id) {
            it.pursuitTargetWorkerId = null
            it.movementPath = emptyList()
            it.movementProgress = 0f
        }
        events.publish {
            PursuitAbandonedEvent(objectId = security.id, targetObjectId = targetId, levelId = it)
        }
    }

    private fun stopSaboteur(security: PlacedShopObject.Worker, target: PlacedShopObject.Worker) {
        val sabotagedMachineId = target.assignedMachineId ?: return
        cancelSabotage(sabotagedMachineId)
        val orientation = Orientation.between(security.position, target.position) ?: security.orientation
        access.updateWorker(security.id) {
            it.pursuitTargetWorkerId = null
            it.movementPath = emptyList()
            it.movementProgress = 0f
            it.orientation = orientation
        }
        events.publish {
            SabotageStoppedEvent(
                objectId = security.id,
                saboteurObjectId = target.id,
                machineId = sabotagedMachineId,
                levelId = it
            )
        }
    }

    private fun pursue(
        security: PlacedShopObject.Worker,
        target: PlacedShopObject.Worker,
        workerProfile: WorkerProfile?
    ) {
        val leadsToTarget = security.movementPath.lastOrNull()?.let { it.manhattanDistanceTo(target.position) <= 1 }
        if (leadsToTarget != true || !isPathStillValid(security)) {
            val path = planSecurityPursuit(security, target, workerProfile) ?: return
            if (path.isEmpty()) return
            access.updateWorker(security.id) {
                it.followPath(path)
                it.orientation = Orientation.between(security.position, path.first()) ?: security.orientation
            }
        }
    }

    private fun beginEscort(
        security: PlacedShopObject.Worker,
        target: PlacedShopObject.Worker,
        visitor: VisitorState
    ) {
        escorts.begin(visitor, security.id)
        access.updateWorker(security.id) {
            it.followPath(emptyList())
            it.orientation = Orientation.between(security.position, target.position) ?: security.orientation
        }
        events.publish {
            VisitorEscortedEvent(
                objectId = target.id,
                guardObjectId = security.id,
                kindId = visitor.kindId,
                tile = target.position,
                levelId = it
            )
        }
    }

    /** Walks beside [visitor], out of its way and out of the door. */
    private fun keepUpWith(
        visitor: PlacedShopObject.Worker,
        security: PlacedShopObject.Worker,
        workerProfile: WorkerProfile?
    ) {
        val heading = security.movementPath.lastOrNull() ?: security.position
        if (heading.manhattanDistanceTo(visitor.position) <= 1 && security.position !in grid.doorTiles) return
        val path = planSecurityPursuit(security, visitor, workerProfile, avoid = grid.doorTiles + visitor.movementPath)
        if (path.isNullOrEmpty()) return
        access.updateWorker(security.id) {
            it.followPath(path)
            it.orientation = Orientation.between(security.position, path.first()) ?: security.orientation
        }
    }

    private fun dispatchFromCamera(
        cameraSecurity: PlacedShopObject.Worker,
        allSecurityWorkers: List<PlacedShopObject.Worker>,
        targets: Targets,
        workerProfilesById: Map<String, WorkerProfile>
    ) {
        val unattended = targets.unattended()
        if (unattended.isEmpty()) return

        val unattendedSorted = unattended.sortedWith(
            compareBy<PlacedShopObject.Worker> { it.position.manhattanDistanceTo(cameraSecurity.position) }
                .thenBy { it.id }
        )

        for (target in unattendedSorted) {
            if (target.id in targets.pursuedIds) continue
            val freeOnFoot = freeOnFootSecurity(allSecurityWorkers, excludeId = cameraSecurity.id)
            val pursuer = if (freeOnFoot != null) {
                freeOnFoot
            } else {
                cameraSecurity
            }
            assignPursuer(pursuer, target, targets.visitorsAtLarge[target.id], workerProfilesById[pursuer.catalogId])
            targets.pursuedIds += target.id
            if (pursuer.id == cameraSecurity.id) {
                return
            }
        }
    }

    private fun handleRoamingSecurity(
        security: PlacedShopObject.Worker,
        profile: WorkerProfile,
        roleProfile: WorkerRoleProfile,
        targets: Targets
    ) {
        val eyesightRadius = roleProfile.eyesightRadius
        if (eyesightRadius != null && eyesightRadius > 0f) {
            val visible = targets.unattended()
                .filter { euclideanDistance(security.position, it.position) <= eyesightRadius }
                .sortedWith(
                    compareBy<PlacedShopObject.Worker> { euclideanDistance(security.position, it.position) }
                        .thenBy { it.id }
                )
            val target = visible.firstOrNull()
            if (target != null) {
                targets.pursuedIds += target.id
                assignPursuer(security, target, targets.visitorsAtLarge[target.id], profile)
                return
            }
        }

        if (security.movementPath.isEmpty()) {
            val path = planSecurityRoamingPath(security, profile)
            if (path.isNotEmpty()) {
                access.updateWorker(security.id) {
                    it.followPath(path)
                    it.orientation = Orientation.between(security.position, path.first()) ?: security.orientation
                }
            }
        }
    }

    private fun freeOnFootSecurity(
        allSecurityWorkers: List<PlacedShopObject.Worker>,
        excludeId: String
    ): PlacedShopObject.Worker? {
        return allSecurityWorkers
            .asSequence()
            .filter { it.id != excludeId }
            .map { access.findObjectById(it.id) as? PlacedShopObject.Worker ?: it }
            .filter { it.assignedMachineId == null }
            .filter { it.pursuitTargetWorkerId == null }
            .filter { it.carriedProductId == null }
            .firstOrNull()
    }

    /** The single place anyone becomes a guard's target, whether spotted on foot or on camera. */
    private fun assignPursuer(
        pursuer: PlacedShopObject.Worker,
        target: PlacedShopObject.Worker,
        visitor: VisitorState?,
        workerProfile: WorkerProfile?
    ) {
        val current = access.findObjectById(pursuer.id) as? PlacedShopObject.Worker ?: return
        val path = planSecurityPursuit(current, target, workerProfile)
        access.updateWorker(current.id) {
            it.pursuitTargetWorkerId = target.id
            it.followPath(path.orEmpty())
            it.orientation = path?.firstOrNull()
                ?.let { first -> Orientation.between(it.position, first) }
                ?: it.orientation
        }
        if (visitor != null) {
            events.publish {
                VisitorSpottedEvent(
                    objectId = current.id,
                    visitorObjectId = target.id,
                    kindId = visitor.kindId,
                    levelId = it
                )
            }
            return
        }
        val sabotagedMachineId = target.assignedMachineId ?: return
        events.publish {
            SaboteurSpottedEvent(
                objectId = current.id,
                saboteurObjectId = target.id,
                machineId = sabotagedMachineId,
                levelId = it
            )
        }
    }

    private fun planSecurityPursuit(
        security: PlacedShopObject.Worker,
        target: PlacedShopObject.Worker,
        workerProfile: WorkerProfile?,
        avoid: Collection<TileCoordinate> = emptySet()
    ): List<TileCoordinate>? {
        val standTiles = grid.orthogonalNeighbors(target.position)
            .filter { tile ->
                tile !in avoid && grid.isBuildable(tile) &&
                    (tile == security.position || !access.isOccupied(tile, ignoreObjectId = security.id))
            }
            .toSet()
        if (standTiles.isEmpty()) {
            return null
        }
        if (security.position in standTiles) {
            return emptyList()
        }
        val pathFinder = movementStrategyResolver.strategyFor(security, workerProfile).pathFinder
        return pathFinder.findPath(
            grid = grid,
            start = security.position,
            goals = standTiles,
            blockedTiles = access.blockedTilesForPath(ignoreWorkerId = security.id)
        )
    }

    private fun planSecurityRoamingPath(
        security: PlacedShopObject.Worker,
        workerProfile: WorkerProfile?
    ): List<TileCoordinate> {
        val roamer = movementStrategyResolver.strategyFor(security, workerProfile).roamer ?: return emptyList()
        val blocked = access.blockedTilesForPath(ignoreWorkerId = security.id)
        return roamer.nextRoam(grid, security.position, blocked, random)
    }

    private fun isPathStillValid(worker: PlacedShopObject.Worker): Boolean {
        return worker.movementPath.none { tile ->
            access.isOccupied(tile, ignoreObjectId = worker.id, ignoreProductId = worker.carriedProductId)
        }
    }

    private fun cancelSabotage(machineId: String) {
        val index = mutableMachineProductionStates.indexOfId(machineId)
        if (index < 0) return
        val productionState = mutableMachineProductionStates[index]
        if (productionState.faultReason != ProductFaultReason.SABOTAGE || productionState.isComplete) return
        mutableMachineProductionStates[index] = productionState.copy(
            faultReason = null,
            progressSeconds = 0f
        )
    }

    private fun euclideanDistance(a: TileCoordinate, b: TileCoordinate): Float {
        val dx = (a.x - b.x).toFloat()
        val dy = (a.y - b.y).toFloat()
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }
}
