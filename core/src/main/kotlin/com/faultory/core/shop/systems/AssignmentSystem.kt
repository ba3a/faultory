package com.faultory.core.shop.systems

import com.faultory.core.content.MachineSlotPosition
import com.faultory.core.content.MachineSlotType
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.AutoAssignSkipReason
import com.faultory.core.encounters.AutoAssignSkippedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.WorkerAssignedEvent
import com.faultory.core.encounters.WorkerAssignmentKind
import com.faultory.core.encounters.WorkerAssignmentRejectedEvent
import com.faultory.core.shop.AssignmentTarget
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopProductState
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.WorkerAssignmentFailureReason
import com.faultory.core.shop.WorkerAssignmentResult
import com.faultory.core.shop.pathfinding.MovementStrategyResolver

/**
 * The rules for sending a worker to an operator slot or a belt-side QA post: eligibility, a
 * free-tile search, a path to it, and the worker-state write that starts the walk.
 *
 * A command handler the [com.faultory.core.screens.shopfloor.AssignmentCommands] calls
 * through the [com.faultory.core.shop.ShopFloor] facade — **not** a scheduled [SimulationSystem].
 * It has no [SimulationPhase] and never runs on the per-frame tick.
 *
 * Takes [QaPostLocator] for the QA-post candidate list, the same collaborator [WorkerObjectiveSystem]
 * uses — neither system reaches into [QaSystem] any more.
 */
internal class AssignmentSystem(
    private val access: AssignmentAccess,
    private val qaPostLocator: QaPostLocator,
    private val movementStrategyResolver: MovementStrategyResolver,
    private val absentWorkers: AbsentWorkers = AbsentWorkers(),
    private val events: ShopFloorEvents = ShopFloorEvents()
) {
    private val grid get() = access.grid
    private val machineSpecsById get() = access.machineSpecsById
    private val activeProducts get() = access.activeProducts
    private val qaInspectionStates get() = access.qaInspectionStates

    fun assignWorkerToMachine(
        workerId: String,
        machineId: String,
        workersById: Map<String, WorkerProfile>
    ): WorkerAssignmentResult =
        commit(workerId, planAssignmentToMachine(workerId, machineId, workersById))
            .also { publishAssignmentOutcome(it, workerId, WorkerAssignmentKind.MACHINE, machineId) }

    /** Without [postTile] the worker takes the nearest free post; with it, that post or none. */
    fun assignWorkerToQa(
        workerId: String,
        workersById: Map<String, WorkerProfile>,
        postTile: TileCoordinate? = null
    ): WorkerAssignmentResult =
        commit(workerId, planAssignmentToQa(workerId, workersById, postTile))
            .also { publishAssignmentOutcome(it, workerId, WorkerAssignmentKind.QA_POST, machineId = null) }

    /**
     * The machines and posts this worker can take now. It runs the same plans as the two assign
     * commands, so a listed target cannot be rejected and an unlisted one cannot be accepted.
     * Costs one path search per target: do not ask every frame.
     */
    fun assignmentTargetsFor(
        workerId: String,
        workersById: Map<String, WorkerProfile>
    ): Set<AssignmentTarget> = buildSet {
        for (machine in access.placedMachines) {
            if (planAssignmentToMachine(workerId, machine.id, workersById) is Plan.Accepted) {
                add(AssignmentTarget.Machine(machine.id))
            }
        }
        for (postTile in qaPostLocator.postSites) {
            if (planAssignmentToQa(workerId, workersById, postTile) is Plan.Accepted) {
                add(AssignmentTarget.QaPost(postTile))
            }
        }
    }

    /** Whether [autoAssign] has anyone to handle. */
    fun hasIdleWorker(): Boolean = access.placedObjects.any { it is PlacedShopObject.Worker && isIdle(it) }

    /** The workers [autoAssign] would handle, in hiring order. */
    fun idleWorkerIds(): List<String> =
        access.placedObjects
            .filterIsInstance<PlacedShopObject.Worker>()
            .filter(::isIdle)
            .map { it.id }

    /**
     * Staffs machines with the hired workers that have no job, in hiring order, and returns how many
     * took one. A worker goes to work only when exactly one machine type is within reach; it then
     * takes the nearest free slot of that type. Anyone else stays put and says why. Never assigns QA.
     * It skips broken machines. A machine whose operator was taken away waits for them; only the
     * player gives it to someone else.
     */
    fun autoAssign(workersById: Map<String, WorkerProfile>): Int =
        idleWorkerIds().count { autoAssignWorker(it, workersById) }

    private fun autoAssignWorker(workerId: String, workersById: Map<String, WorkerProfile>): Boolean {
        val plans = reachableMachinePlans(workerId, workersById)
        val plan = plans.singleOrNull()
        if (plan == null) {
            val reason = if (plans.isEmpty()) AutoAssignSkipReason.NO_MACHINE else AutoAssignSkipReason.AMBIGUOUS
            events.publish { AutoAssignSkippedEvent(objectId = workerId, reason = reason, levelId = it) }
            return false
        }
        val result = commit(workerId, plan)
        val machineId = (result as? WorkerAssignmentResult.Success)?.worker?.assignedMachineId
        publishAssignmentOutcome(result, workerId, WorkerAssignmentKind.MACHINE, machineId, isAutomatic = true)
        return result is WorkerAssignmentResult.Success
    }

    /** One plan per unstaffed machine type this worker can operate and reach. */
    private fun reachableMachinePlans(
        workerId: String,
        workersById: Map<String, WorkerProfile>
    ): List<Plan.Accepted> {
        val worker = assignableWorker(workerId) ?: return emptyList()
        val workerProfile = workersById[worker.catalogId] ?: return emptyList()
        val staffedMachineIds = access.placedObjects
            .filterIsInstance<PlacedShopObject.Worker>()
            .mapNotNullTo(HashSet()) { it.assignedMachineId } + absentWorkers.waitingMachineIds
        return access.workingMachines
            .filter { it.id !in staffedMachineIds }
            .groupBy { it.catalogId }
            .mapNotNull { (catalogId, machines) ->
                val spec = machineSpecsById[catalogId]
                    ?.takeIf { it.type != MachineType.QA && it.canAcceptOperator(workerProfile, workersById) }
                    ?: return@mapNotNull null
                planRouteToOperatorSlot(worker, workerProfile, spec, machines) as? Plan.Accepted
            }
    }

    /**
     * Both outcomes are published: a rejection is as much a story beat as a success, and the
     * failure counters are what tell a tutorial or hint system that the player is stuck.
     */
    private fun publishAssignmentOutcome(
        result: WorkerAssignmentResult,
        workerId: String,
        assignment: WorkerAssignmentKind,
        machineId: String?,
        isAutomatic: Boolean = false
    ) {
        when (result) {
            is WorkerAssignmentResult.Success -> events.publish {
                WorkerAssignedEvent(
                    objectId = workerId,
                    assignment = assignment,
                    machineId = machineId,
                    workerRole = result.worker.workerRole,
                    isAutomatic = isAutomatic,
                    levelId = it
                )
            }

            is WorkerAssignmentResult.Failure -> events.publish {
                WorkerAssignmentRejectedEvent(
                    objectId = workerId,
                    assignment = assignment,
                    machineId = machineId,
                    reason = result.reason,
                    levelId = it
                )
            }
        }
    }

    private fun planAssignmentToMachine(
        workerId: String,
        machineId: String,
        workersById: Map<String, WorkerProfile>
    ): Plan {
        val worker = assignableWorker(workerId) ?: return fail(WorkerAssignmentFailureReason.WORKER_NOT_FOUND)
        if (isWorkerBusy(worker)) return fail(WorkerAssignmentFailureReason.WORKER_BUSY)
        val workerProfile = workersById[worker.catalogId]
            ?: return fail(WorkerAssignmentFailureReason.WORKER_NOT_FOUND)
        val machine = machineById(machineId) ?: return fail(WorkerAssignmentFailureReason.MACHINE_NOT_FOUND)
        val machineSpec = machineSpecsById[machine.catalogId]
            ?: return fail(WorkerAssignmentFailureReason.MACHINE_NOT_FOUND)
        if (!machineSpec.canAcceptOperator(workerProfile, workersById)) {
            return fail(WorkerAssignmentFailureReason.INELIGIBLE_OPERATOR)
        }

        return planRouteToOperatorSlot(worker, workerProfile, machineSpec, listOf(machine))
    }

    /** One search over the free operator slots of [machines], which share [machineSpec]. */
    private fun planRouteToOperatorSlot(
        worker: PlacedShopObject.Worker,
        workerProfile: WorkerProfile,
        machineSpec: MachineSpec,
        machines: List<PlacedShopObject.Machine>
    ): Plan {
        val slotsByAccessTile = machines
            .flatMap { machine -> freeOperatorSlots(machine, worker).map { it.accessTile to (machine to it) } }
            .toMap()
        if (slotsByAccessTile.isEmpty()) return fail(WorkerAssignmentFailureReason.NO_FREE_NEIGHBOR_TILE)

        return routeWorkerTo(
            worker = worker,
            workerProfile = workerProfile,
            goalsByAccessTile = slotsByAccessTile,
            fallbackOrientation = { (_, slot) -> slot.side.opposite() }
        ) { assigned, (machine, slot), path, orientation ->
            assigned.orientation = orientation
            assigned.workerRole = machineSpec.requiredOperatorRole()
            assigned.assignedMachineId = machine.id
            assigned.assignedSlotIndex = slot.slotIndex
            assigned.qaPostTile = null
            assigned.followPath(path)
        }
    }

    private fun planAssignmentToQa(
        workerId: String,
        workersById: Map<String, WorkerProfile>,
        postTile: TileCoordinate?
    ): Plan {
        val worker = assignableWorker(workerId) ?: return fail(WorkerAssignmentFailureReason.WORKER_NOT_FOUND)
        if (isWorkerBusy(worker)) return fail(WorkerAssignmentFailureReason.WORKER_BUSY)
        val workerProfile = workersById[worker.catalogId]
            ?: return fail(WorkerAssignmentFailureReason.WORKER_NOT_FOUND)
        if (workerProfile.profileFor(WorkerRole.QA)?.isEmployableAsQa != true) {
            return fail(WorkerAssignmentFailureReason.INELIGIBLE_QA)
        }

        val candidatesByPost = qaPostLocator.collectPostCandidates(ignoreWorkerId = worker.id)
            .filter { postTile == null || it.postTile == postTile }
            .associateBy { it.postTile }
        if (candidatesByPost.isEmpty()) return fail(WorkerAssignmentFailureReason.NO_QA_POST)

        return routeWorkerTo(
            worker = worker,
            workerProfile = workerProfile,
            goalsByAccessTile = candidatesByPost,
            fallbackOrientation = { it.orientation }
        ) { assigned, post, path, orientation ->
            assigned.orientation = orientation
            assigned.workerRole = WorkerRole.QA
            assigned.assignedMachineId = null
            assigned.assignedSlotIndex = null
            assigned.qaPostTile = post.postTile
            assigned.followPath(path)
        }
    }

    /**
     * The shared tail of both plans: one multi-goal BFS to the candidate access tiles, resolve
     * which candidate the path actually reached, face the walk (or the target when already there),
     * and hand back the role-specific worker write. Nothing changes until [commit] runs it.
     *
     * [assign] receives `(worker, target, path, facing orientation)` and writes the role-specific
     * fields onto the worker.
     */
    private fun <T> routeWorkerTo(
        worker: PlacedShopObject.Worker,
        workerProfile: WorkerProfile?,
        goalsByAccessTile: Map<TileCoordinate, T>,
        fallbackOrientation: (T) -> Orientation,
        assign: (PlacedShopObject.Worker, T, List<TileCoordinate>, Orientation) -> Unit
    ): Plan {
        val path = movementStrategyResolver.strategyFor(worker, workerProfile).pathFinder.findPath(
            grid = grid,
            start = worker.position,
            goals = goalsByAccessTile.keys,
            blockedTiles = access.blockedTilesForPath(ignoreWorkerId = worker.id)
        ) ?: return fail(WorkerAssignmentFailureReason.NO_PATH)

        val destinationTile = path.lastOrNull() ?: worker.position
        val target = goalsByAccessTile[destinationTile] ?: return fail(WorkerAssignmentFailureReason.NO_PATH)

        val orientation = when {
            path.isNotEmpty() -> Orientation.between(worker.position, path.first())
            else -> fallbackOrientation(target)
        } ?: worker.orientation

        return Plan.Accepted { assign(it, target, path, orientation) }
    }

    /** Runs an accepted plan inside [PlacedObjectWrites.updateWorker], which reconciles the indexes. */
    private fun commit(workerId: String, plan: Plan): WorkerAssignmentResult = when (plan) {
        is Plan.Rejected -> WorkerAssignmentResult.Failure(plan.reason)
        is Plan.Accepted -> access.updateWorker(workerId, plan.write)
            ?.let { WorkerAssignmentResult.Success(it) }
            ?: WorkerAssignmentResult.Failure(WorkerAssignmentFailureReason.WORKER_NOT_FOUND)
    }

    private fun freeOperatorSlots(
        machine: PlacedShopObject.Machine,
        worker: PlacedShopObject.Worker
    ): List<MachineSlotPosition> {
        return access.slotPositionsFor(machine, MachineSlotType.OPERATOR).filter { slot ->
            !isOperatorSlotReserved(machine.id, slot.slotIndex, ignoreWorkerId = worker.id) &&
                grid.isBuildable(slot.accessTile) &&
                slot.accessTile !in grid.doorTiles &&
                !isProductBlocking(slot.accessTile) &&
                (slot.accessTile == worker.position || !access.isOccupied(slot.accessTile, ignoreObjectId = worker.id))
        }
    }

    /** Hired workers only: a spawned unit, such as a cleaner, takes no orders. */
    private fun assignableWorker(workerId: String): PlacedShopObject.Worker? =
        (access.findObjectById(workerId) as? PlacedShopObject.Worker)?.takeUnless { it.isSpawned }

    private fun machineById(machineId: String): PlacedShopObject.Machine? =
        access.findObjectById(machineId) as? PlacedShopObject.Machine

    /** Hired, with no machine and no post, and nothing in hand. */
    private fun isIdle(worker: PlacedShopObject.Worker): Boolean =
        !worker.isSpawned &&
            worker.assignedMachineId == null &&
            worker.qaPostTile == null &&
            !isWorkerBusy(worker)

    /** Who is in the middle of a hand-over is about to hold a product. */
    private fun isWorkerBusy(worker: PlacedShopObject.Worker): Boolean =
        worker.carriedProductId != null || worker.id in absentWorkers ||
            access.animationStateFor(worker.id).interaction != null ||
            qaInspectionStates.any { it.inspectorObjectId == worker.id }

    private fun isOperatorSlotReserved(
        machineId: String,
        slotIndex: Int,
        ignoreWorkerId: String? = null
    ): Boolean {
        return access.placedObjects.filterIsInstance<PlacedShopObject.Worker>().any { placedObject ->
            placedObject.id != ignoreWorkerId &&
                placedObject.assignedMachineId == machineId &&
                placedObject.assignedSlotIndex == slotIndex
        }
    }

    private fun isProductBlocking(tile: TileCoordinate): Boolean {
        return activeProducts.any { it.state != ShopProductState.CARRIED && it.tile == tile }
    }

    private fun fail(reason: WorkerAssignmentFailureReason) = Plan.Rejected(reason)

    private sealed interface Plan {
        class Accepted(val write: (PlacedShopObject.Worker) -> Unit) : Plan
        class Rejected(val reason: WorkerAssignmentFailureReason) : Plan
    }
}
