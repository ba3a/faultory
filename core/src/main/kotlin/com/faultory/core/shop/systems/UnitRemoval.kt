package com.faultory.core.shop.systems

import com.faultory.core.encounters.ProductDestroyedEvent
import com.faultory.core.encounters.ProductPlacedOnBeltEvent
import com.faultory.core.encounters.ProductPlacedOnFloorEvent
import com.faultory.core.encounters.PursuitAbandonedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.shop.QaInspectionState
import com.faultory.core.shop.ShopProduct
import com.faultory.core.shop.ShopProductState
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.manhattanDistanceTo

/**
 * Takes a unit off the floor without losing a product or leaving anything that points at it: held
 * and stored products go to free tiles, its unfinished batch or inspection is cancelled, and every
 * other record that names it is cleared. [PlacementSystem.sell] decides who may go and for how much.
 */
internal class UnitRemoval(
    private val access: PlacementAccess,
    private val interactions: InteractionCanceller,
    private val events: ShopFloorEvents = ShopFloorEvents()
) {
    private val grid get() = access.grid

    fun remove(unit: PlacedShopObject) {
        interactions.cancel(unit.id)
        val footprint = access.occupiedTilesFor(unit)
        val contents = if (unit is PlacedShopObject.Machine) contentsOf(unit) else emptyList()
        val inspection = access.qaInspectionStates.firstOrNull { it.inspectorObjectId == unit.id }
        val heldProductIds = access.activeProducts
            .filter { it.holderObjectId == unit.id || it.carrierWorkerId == unit.id }
            .map { it.id }

        access.mutableQaInspectionStates.removeAll { it.inspectorObjectId == unit.id }
        access.mutableMachineProductionStates.removeAll { it.machineId == unit.id }
        // Also drops the recipe row, animation and replan state, and frees the unit's tiles.
        access.removePlacedObject(unit.id)

        heldProductIds.forEach { releaseHeld(it, unit, inspection) }
        contents.forEach { releaseStored(it, unit.id, footprint) }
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

    /**
     * A carried product stays where the worker stood. An inspected one returns to its belt tile, or,
     * if the belt has moved another product there, to the nearest free belt tile: only a product on
     * the belt can be inspected again.
     */
    private fun releaseHeld(productId: String, unit: PlacedShopObject, inspection: QaInspectionState?) {
        val inspectedAt = inspection?.takeIf { it.productId == productId }?.beltTile
        val origin = inspectedAt ?: unit.position
        val tile = origin.takeIf { isFree(it, productId) }
            ?: inspectedAt?.let { nearestFreeTile(setOf(it)) { candidate -> candidate in grid.beltTiles } }
            ?: nearestFreeTile(setOf(origin)) { true }
        val product = access.updateProduct(productId) {
            it.carrierWorkerId = null
            it.holderObjectId = null
            it.reworkTargetMachineId = null
            it.beltProgress = 0f
            if (tile != null) {
                it.state = stateAt(tile)
                it.tile = tile
            }
        } ?: return
        if (tile == null) destroy(product, unit.id) else publishPlaced(product, tile, unit.id)
    }

    private fun releaseStored(product: ShopProduct, unitId: String, footprint: Set<TileCoordinate>) {
        val tile = nearestFreeTile(footprint) { it !in grid.beltTiles }
        if (tile == null) {
            destroy(product, unitId)
            return
        }
        product.tile = tile
        access.addProduct(product)
        publishPlaced(product, tile, unitId)
    }

    private fun isFree(tile: TileCoordinate, productId: String? = null): Boolean =
        grid.isBuildable(tile) && !access.isOccupied(tile, ignoreProductId = productId)

    private fun nearestFreeTile(
        origin: Set<TileCoordinate>,
        allowed: (TileCoordinate) -> Boolean
    ): TileCoordinate? = grid.floor.xRange.asSequence()
        .flatMap { x -> grid.floor.yRange.asSequence().map { y -> TileCoordinate(x, y) } }
        .filter { allowed(it) && it !in grid.doorTiles && isFree(it) }
        .minWithOrNull(
            compareBy<TileCoordinate> { tile -> origin.minOf { tile.manhattanDistanceTo(it) } }
                .thenBy { it.y }
                .thenBy { it.x }
        )

    private fun stateAt(tile: TileCoordinate): ShopProductState =
        if (tile in grid.beltTiles) ShopProductState.ON_BELT else ShopProductState.ON_FLOOR

    private fun publishPlaced(product: ShopProduct, tile: TileCoordinate, byObjectId: String) {
        events.publish {
            if (product.state == ShopProductState.ON_BELT) {
                ProductPlacedOnBeltEvent(product.id, product.productId, tile, byObjectId, it)
            } else {
                ProductPlacedOnFloorEvent(product.id, product.productId, tile, byObjectId, it)
            }
        }
    }

    /** The floor is full: the product goes, but not without a trace. */
    private fun destroy(product: ShopProduct, unitId: String) {
        access.removeProduct(product.id)
        events.publish {
            ProductDestroyedEvent(unitId, product.id, product.productId, product.faultReason, it)
        }
    }

    /** Ids can be issued again after a reload, so nothing may keep naming a removed unit. */
    private fun clearReferences(unitId: String) {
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

    private fun abandonPursuit(workerId: String, saboteurId: String) {
        access.updateWorker(workerId) {
            it.pursuitTargetWorkerId = null
            it.movementPath = emptyList()
            it.movementProgress = 0f
        }
        events.publish { PursuitAbandonedEvent(objectId = workerId, saboteurObjectId = saboteurId, levelId = it) }
    }
}
