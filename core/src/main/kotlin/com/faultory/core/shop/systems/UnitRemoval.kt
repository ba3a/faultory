package com.faultory.core.shop.systems

import com.faultory.core.encounters.PursuitAbandonedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.shop.PlacedShopObject

/**
 * Takes a unit off the floor without losing a product or leaving anything that points at it: held
 * and stored products go to free tiles, its unfinished batch or inspection is cancelled, and every
 * other record that names it is cleared. [PlacementSystem.sell] decides who may go and for how much.
 */
internal class UnitRemoval(
    private val access: PlacementAccess,
    private val interactions: InteractionCanceller,
    private val absentWorkers: AbsentWorkers = AbsentWorkers(),
    private val updates: MachineUpdates = MachineUpdates(),
    private val events: ShopFloorEvents = ShopFloorEvents()
) {
    private val emptying = UnitEmptying(access, events)

    fun remove(unit: PlacedShopObject) {
        interactions.cancel(unit.id)
        // Also drops the animation and replan state, and frees the unit's tiles for its products.
        emptying.empty(unit) { access.removePlacedObject(unit.id) }
        clearReferences(unit.id)
    }

    /** Ids can be issued again after a reload, so nothing may keep naming a removed unit. */
    private fun clearReferences(unitId: String) {
        absentWorkers.forgetMachine(unitId)
        updates.forgetMachine(unitId)
        for (worker in access.placedWorkers) {
            if (worker.assignedMachineId == unitId) unassign(worker.id)
            if (worker.pursuitTargetWorkerId == unitId) abandonPursuit(worker.id, unitId)
        }
        val referring = access.activeProducts.filter {
            it.reworkTargetMachineId == unitId || unitId in it.inspectedByObjectIds
        }.map { it.id }
        for (productId in referring) {
            access.updateProduct(productId) {
                if (it.reworkTargetMachineId == unitId) it.reworkTargetMachineId = null
                it.inspectedByObjectIds -= unitId
            }
        }
    }

    private fun unassign(workerId: String) {
        access.updateWorker(workerId) {
            it.assignedMachineId = null
            it.assignedSlotIndex = null
            it.movementPath = emptyList()
            it.movementProgress = 0f
        }
        access.updateReplanState(workerId) { WorkerReplanState() }
    }

    private fun abandonPursuit(workerId: String, targetId: String) {
        access.updateWorker(workerId) {
            it.pursuitTargetWorkerId = null
            it.movementPath = emptyList()
            it.movementProgress = 0f
        }
        events.publish { PursuitAbandonedEvent(objectId = workerId, targetObjectId = targetId, levelId = it) }
    }
}
