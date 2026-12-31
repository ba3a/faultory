package com.faultory.core.screens.shopfloor

import com.faultory.core.shop.MachineProductionState
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopProduct

/**
 * One frame's worth of the shop floor, resolved once and read by every [ShopFloorLayer].
 *
 * Layers used to each re-iterate [com.faultory.core.shop.ShopFloor] and re-call
 * [ShopFloorGeometry.renderPositionFor] — `PlacedObjectRenderer` alone walks the entity lists in both
 * its fill and its line pass. Capturing the lists and their resolved positions in one value collapses
 * that to a single pass and means a new read-only layer needs nothing injected but this.
 *
 * **What a frame freezes is list membership and the resolved positions — not field values.** The
 * simulation mutates its records in place, and these lists hold those records, so a frame is valid
 * only for the frame it was captured in. [ShopFloorFrameFactory.capture] runs at the top of
 * [com.faultory.core.screens.ShopFloorScreen]'s render, after the simulation has stepped and before
 * any layer runs, and nothing may hold a frame past that render. Copying the records instead would
 * put back most of the per-frame garbage the in-place simulation exists to remove, for data nothing
 * reads after the next tick.
 *
 * Carries no LibGDX type, so the render-planning path is exercisable without a GL context.
 *
 * Sprite-specific geometry — socket placement, handover interpolation, machine footprint centres — is
 * deliberately *not* here: it is resolved per fragment inside [EntitySpriteLayer], not per entity.
 */
class ShopFloorFrame(
    val placedObjects: List<PlacedShopObject>,
    val activeProducts: List<ShopProduct>,
    val machineProductionStates: List<MachineProductionState>,
    private val positionsByObjectId: Map<String, RenderPosition>,
    private val positionsByProductId: Map<String, RenderPosition>,
    private val liftById: (objectId: String) -> Float = { 0f }
) {
    /** How far above its position an effect draws the object. It moves nothing else: not its order, not its walk. */
    fun liftOf(placedObject: PlacedShopObject): Float = liftById(placedObject.id)

    /** The object's resolved position. Non-null for every object in [placedObjects]. */
    fun renderPositionOf(placedObject: PlacedShopObject): RenderPosition =
        positionsByObjectId.getValue(placedObject.id)

    /**
     * The product's resolved position, or null when it has none — a carried product whose holder or
     * hands socket could not be resolved, matching [ShopFloorGeometry.renderPositionFor].
     */
    fun renderPositionOf(product: ShopProduct): RenderPosition? = positionsByProductId[product.id]
}
