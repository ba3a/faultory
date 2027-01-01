package com.faultory.core.shop.systems

import com.faultory.core.encounters.PursuitAbandonedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.shop.ShopProduct
import com.faultory.core.shop.ShopProductState

/**
 * Takes a unit off the floor without losing a product or leaving anything that points at it: held
 * and stored products go to free tiles, its unfinished batch or inspection is cancelled, and every
 * other record that names it is cleared. [PlacementSystem.sell] decides who may go and for how much.
 */
internal class UnitRemoval(
    private val access: PlacementAccess,
    private val interactions: InteractionCanceller,
    private val absentWorkers: AbsentWorkers = AbsentWorkers(),
    private val events: ShopFloorEvents = ShopFloorEvents()
) {
    private val release = ProductRelease(access, events)

    fun remove(unit: PlacedShopObject) {
        interactions.cancel(unit.id)
        val footprint = access.occupiedTilesFor(unit)
        val contents = if (unit is PlacedShopObject.Machine) contentsOf(unit) else emptyList()
        val inspection = access.qaInspectionStates.firstOrNull { it.inspectorObjectId == unit.id }
        val heldProductIds = release.heldBy(unit.id)

        access.mutableQaInspectionStates.removeAll { it.inspectorObjectId == unit.id }
        access.mutableMachineProductionStates.removeAll { it.machineId == unit.id }
        // Also drops the recipe row, animation and replan state, and frees the unit's tiles.
        access.removePlacedObject(unit.id)

        heldProductIds.forEach { release.releaseHeld(it, unit, inspection) }
        contents.forEach { release.releaseStored(it, unit.id, footprint) }
        clearReferences(unit.id)
    }

    /** Everything inside [machine], as floor products that do not have a tile yet. */
    private fun contentsOf(machine: PlacedShopObject.Machine): List<ShopProduct> = buildList {
        fun add(id: String, productId: String, faultReason: ProductFaultReason?) {
            add(ShopProduct(id, productId, machine.id, faultReason, ShopProductState.ON_FLOOR))
        }

        // A finished batch that has not reached the output queue yet; an unfinished one is lost.
        access.machineProductionStateFor(machine.id)
            ?.takeIf { it.isComplete }
            ?.let { add(it.productInstanceId, it.productId, it.faultReason) }
        val recipeState = access.machineRecipeStateFor(machine.id)
        recipeState?.outputQueue?.forEach { add(it.productInstanceId, it.productId, it.faultReason) }
        recipeState?.inputBuffer?.forEach { (productId, count) ->
            val faults = recipeState.inputFaults[productId].orEmpty()
            repeat(count) { add(access.createProductId(), productId, faults.getOrNull(it)) }
        }
        // Rejects are only counted, so their original reason is gone; they come back as defects.
        val recipe = access.machineSpecsById[machine.catalogId]?.recipe ?: return@buildList
        repeat(machine.faultyInventoryCount) {
            add(access.createProductId(), recipe.outputProductId, ProductFaultReason.PRODUCTION_DEFECT)
        }
    }

    /** Ids can be issued again after a reload, so nothing may keep naming a removed unit. */
    private fun clearReferences(unitId: String) {
        absentWorkers.forgetMachine(unitId)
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
