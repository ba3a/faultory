package com.faultory.core.shop.systems

import com.faultory.core.encounters.ProductDestroyedEvent
import com.faultory.core.encounters.ProductPlacedOnBeltEvent
import com.faultory.core.encounters.ProductPlacedOnFloorEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.QaInspectionState
import com.faultory.core.shop.ShopProduct
import com.faultory.core.shop.ShopProductState
import com.faultory.core.shop.TileCoordinate

/**
 * Puts the products of a unit that lets go of them on free tiles. Only when the floor is full is a
 * product destroyed, and that publishes an event.
 */
internal class ProductRelease(
    private val access: ProductReleaseAccess,
    private val events: ShopFloorEvents = ShopFloorEvents()
) {
    private val grid get() = access.grid
    private val freeTiles = FreeTiles(world = access, occupancy = access)

    /** The products that the unit [unitId] has in its hands or inspects. */
    fun heldBy(unitId: String): List<String> = access.activeProducts
        .filter { it.holderObjectId == unitId || it.carrierWorkerId == unitId }
        .map { it.id }

    /**
     * A carried product stays where the worker stood. An inspected one returns to its belt tile, or,
     * if the belt has moved another product there, to the nearest free belt tile: only a product on
     * the belt can be inspected again.
     */
    fun releaseHeld(productId: String, unit: PlacedShopObject, inspection: QaInspectionState?) {
        val inspectedAt = inspection?.takeIf { it.productId == productId }?.beltTile
        val origin = inspectedAt ?: unit.position
        val tile = origin.takeIf { freeTiles.isFree(it, productId) }
            ?: inspectedAt?.let { freeTiles.nearest(setOf(it)) { candidate -> candidate in grid.beltTiles } }
            ?: freeTiles.nearest(setOf(origin)) { true }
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

    /**
     * Puts [product], which the unit [unitId] on [footprint] had inside, on the floor beside it. It
     * keeps a workplace free as long as it can, as nobody could get to their job through a product.
     */
    fun releaseStored(product: ShopProduct, unitId: String, footprint: Set<TileCoordinate>) {
        val workplaces = access.workplaceTiles()
        val tile = freeTiles.nearest(footprint) { it !in grid.beltTiles && it !in workplaces }
            ?: freeTiles.nearestOnFloor(footprint)
        if (tile == null) {
            destroy(product, unitId)
            return
        }
        product.tile = tile
        access.addProduct(product)
        publishPlaced(product, tile, unitId)
    }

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
}
