package com.faultory.core.shop.systems

import com.faultory.core.config.GameConfig
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.WorkerReturnedEvent
import com.faultory.core.shop.AbsentWorker
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.manhattanDistanceTo

/**
 * Sees each of the [absentWorkers] out of the shop and, when their time away is up, lets them in
 * again at the nearest door. They take the job they left if it is still free, and have none
 * otherwise; [WorkerObjectiveSystem] walks them there.
 */
internal class AbsentWorkerSystem(
    private val access: AbsentWorkerAccess,
    private val absentWorkers: AbsentWorkers,
    private val wayOut: WayOut,
    private val doorKeeper: DoorKeeper,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : SimulationSystem {
    private val grid get() = access.grid
    private val release = ProductRelease(access, events)

    override val phase = SimulationPhase.VISITORS

    override fun step(context: SystemContext) {
        for (absent in absentWorkers.all.toList()) {
            if (absent.isWalkingOut) walkOut(absent, context) else comeBack(absent, context)
        }
    }

    private fun walkOut(saved: AbsentWorker, context: SystemContext) {
        val worker = access.findObjectById(saved.worker.id) as? PlacedShopObject.Worker ?: return
        val blockedSeconds =
            wayOut.blockedSeconds(worker, saved.blockedAt, saved.blockedSeconds, context.deltaSeconds)
        if (wayOut.isOut(worker, blockedSeconds)) {
            // The row was made when they held nothing, so a product they got since would be lost.
            release.heldBy(worker.id).forEach { release.releaseHeld(it, worker, inspection = null) }
            access.removePlacedObject(worker.id)
            absentWorkers.put(
                AbsentWorker(saved.worker.copy(position = worker.position), remainingSeconds = saved.remainingSeconds)
            )
            return
        }
        val replanSeconds = (saved.replanSeconds - context.deltaSeconds).coerceAtLeast(0f)
        val needsPath = worker.movementPath.isEmpty() && replanSeconds <= 0f &&
            !access.animationStateFor(worker.id).isBusy
        absentWorkers.put(
            saved.copy(
                blockedSeconds = blockedSeconds,
                blockedAt = worker.position,
                replanSeconds = if (needsPath) GameConfig.workerReplanCooldownBaseSeconds else replanSeconds
            )
        )
        if (!needsPath) return
        val path = wayOut.pathFor(worker, context.workerProfilesById)
        if (path.isNullOrEmpty()) return
        access.updateWorker(worker.id) {
            it.followPath(path)
            it.orientation = Orientation.between(it.position, path.first()) ?: it.orientation
        }
    }

    private fun comeBack(saved: AbsentWorker, context: SystemContext) {
        val absent = saved.copy(
            remainingSeconds = (saved.remainingSeconds - context.deltaSeconds).coerceAtLeast(0f)
        )
        absentWorkers.put(absent)
        if (absent.remainingSeconds > 0f) return
        val door = grid.doors.minByOrNull { it.tile.manhattanDistanceTo(absent.worker.position) } ?: return
        if (access.isOccupied(door.tile)) {
            doorKeeper.clear(door.tile, context.workerProfilesById)
            return
        }
        absentWorkers.remove(absent.worker.id)
        val returning = absent.worker.copy(position = door.tile, orientation = door.side.opposite())
        if (!isJobFree(returning)) {
            returning.assignedMachineId = null
            returning.assignedSlotIndex = null
            returning.qaPostTile = null
        }
        access.addPlacedObject(returning)
        events.publish { WorkerReturnedEvent(objectId = returning.id, tile = door.tile, levelId = it) }
    }

    /** Whether the machine or the post of [worker] still stands and nobody else has it. */
    private fun isJobFree(worker: PlacedShopObject.Worker): Boolean {
        val post = worker.qaPostTile
        if (post != null) {
            return access.placedWorkers.none { it.qaPostTile == post } &&
                access.placedMachines.none { post in access.occupiedTilesFor(it) }
        }
        return access.assignedSlotFor(worker) != null && access.placedWorkers.none {
            it.assignedMachineId == worker.assignedMachineId && it.assignedSlotIndex == worker.assignedSlotIndex
        }
    }
}
