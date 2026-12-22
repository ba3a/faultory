package com.faultory.core.screens.shopfloor

import com.faultory.core.shop.AssignmentTarget
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.WorkerAssignmentResult

/**
 * The screen's one way to assign a worker, shared by drag, pending click and the context menu. A
 * rejection always blinks: the target if there is one, otherwise the worker.
 */
class AssignmentCommands(
    private val shopFloor: ShopFloor,
    private val catalogLookup: CatalogLookup,
    private val failureBlink: FailureBlinkController,
    private val shiftLifecycle: ShiftLifecycleController
) {
    /** What pointing at [tile] asks for, taken or not; null when it asks for nothing. */
    fun targetAt(tile: TileCoordinate?): AssignmentTarget? {
        if (tile == null) return null
        val machine = shopFloor.objectAt(tile) as? PlacedShopObject.Machine
        return when {
            machine != null -> AssignmentTarget.Machine(machine.id)
            shopFloor.isQaPostSite(tile) -> AssignmentTarget.QaPost(tile)
            else -> null
        }
    }

    /** Returns whether the worker took [target]. */
    fun assign(workerId: String, target: AssignmentTarget): Boolean {
        val workers = catalogLookup.workerProfilesById
        val result = when (target) {
            is AssignmentTarget.Machine -> shopFloor.assignWorkerToMachine(workerId, target.machineId, workers)
            is AssignmentTarget.QaPost -> shopFloor.assignWorkerToQa(workerId, workers, target.tile)
        }
        return conclude(result) {
            when (target) {
                is AssignmentTarget.Machine -> failureBlink.start(target.machineId)
                is AssignmentTarget.QaPost -> failureBlink.start(target.tile)
            }
        }
    }

    fun assignToNearestPost(workerId: String): Boolean =
        conclude(shopFloor.assignWorkerToQa(workerId, catalogLookup.workerProfilesById)) {
            failureBlink.start(workerId)
        }

    private fun conclude(result: WorkerAssignmentResult, blink: () -> Unit): Boolean = when (result) {
        is WorkerAssignmentResult.Success -> {
            shiftLifecycle.markDirty()
            true
        }

        is WorkerAssignmentResult.Failure -> {
            blink()
            false
        }
    }
}
