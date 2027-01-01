package com.faultory.core.shop.systems

import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.shop.ShopProduct
import com.faultory.core.shop.ShopProductState

/**
 * Makes a unit let go of everything it holds and has inside, without losing a product: all of it goes
 * to free tiles. Its batch and its inspection end; only an unfinished batch is lost.
 */
internal class UnitEmptying(
    private val access: UnitEmptyingAccess,
    events: ShopFloorEvents = ShopFloorEvents()
) {
    private val release = ProductRelease(access, events)

    /** [beforeRelease] runs when [unit] is empty and its products have no tile yet. */
    fun empty(unit: PlacedShopObject, beforeRelease: () -> Unit = {}) {
        val footprint = access.occupiedTilesFor(unit)
        val contents = if (unit is PlacedShopObject.Machine) contentsOf(unit) else emptyList()
        val inspection = access.qaInspectionStates.firstOrNull { it.inspectorObjectId == unit.id }
        val heldProductIds = release.heldBy(unit.id)

        access.mutableQaInspectionStates.removeAll { it.inspectorObjectId == unit.id }
        access.mutableMachineProductionStates.removeAll { it.machineId == unit.id }
        access.mutableMachineRecipeStates.removeAll { it.machineId == unit.id }
        beforeRelease()

        heldProductIds.forEach { release.releaseHeld(it, unit, inspection) }
        contents.forEach { release.releaseStored(it, unit.id, footprint) }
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
}
