package com.faultory.core.shop.systems

import com.faultory.core.encounters.ProductionCancelledEvent
import com.faultory.core.encounters.PursuitAbandonedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.WorkerTakenEvent
import com.faultory.core.shop.AbsentWorker
import com.faultory.core.shop.PlacedShopObject

/**
 * Takes a worker from their job: whatever they were doing ends, and they walk out of the shop. Only
 * the unfinished batch is lost; every product goes to a free tile.
 */
internal class WorkerTaking(
    private val access: WorkerTakingAccess,
    private val interactions: InteractionCanceller,
    private val absentWorkers: AbsentWorkers,
    private val events: ShopFloorEvents = ShopFloorEvents()
) {
    private val release = ProductRelease(access, events)

    /** [takerId] takes [worker], who comes back [absenceSeconds] after they have left the shop. */
    fun take(worker: PlacedShopObject.Worker, takerId: String, absenceSeconds: Float) {
        interactions.cancel(worker.id)
        cancelBatchOf(worker)
        dropProductsOf(worker)
        val pursuedId = worker.pursuitTargetWorkerId
        absentWorkers.put(
            AbsentWorker(
                worker = worker.copy(
                    carriedProductId = null,
                    movementPath = emptyList(),
                    movementProgress = 0f,
                    pursuitTargetWorkerId = null
                ),
                remainingSeconds = absenceSeconds,
                isWalkingOut = true
            )
        )
        // Without a role and a job, no other system gives them anything to do.
        access.updateWorker(worker.id) {
            it.workerRole = null
            it.assignedMachineId = null
            it.assignedSlotIndex = null
            it.qaPostTile = null
            it.carriedProductId = null
            it.pursuitTargetWorkerId = null
            it.followPath(emptyList())
        }
        if (pursuedId != null) {
            events.publish { PursuitAbandonedEvent(objectId = worker.id, targetObjectId = pursuedId, levelId = it) }
        }
        events.publish {
            WorkerTakenEvent(objectId = worker.id, visitorObjectId = takerId, tile = worker.position, levelId = it)
        }
    }

    private fun cancelBatchOf(worker: PlacedShopObject.Worker) {
        val machine = worker.assignedMachineId?.let(access::findObjectById) ?: return
        val batch = access.machineProductionStateFor(machine.id)?.takeUnless { it.isComplete } ?: return
        access.mutableMachineProductionStates.removeAll { it.machineId == machine.id }
        events.publish {
            ProductionCancelledEvent(
                machineId = machine.id,
                productInstanceId = batch.productInstanceId,
                productId = batch.productId,
                levelId = it
            )
        }
    }

    private fun dropProductsOf(worker: PlacedShopObject.Worker) {
        val inspection = access.qaInspectionStates.firstOrNull { it.inspectorObjectId == worker.id }
        access.mutableQaInspectionStates.removeAll { it.inspectorObjectId == worker.id }
        release.heldBy(worker.id).forEach { release.releaseHeld(it, worker, inspection) }
    }
}
