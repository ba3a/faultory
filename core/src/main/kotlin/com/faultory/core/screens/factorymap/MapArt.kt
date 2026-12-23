package com.faultory.core.screens.factorymap

import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.faultory.core.config.DebugFlags
import com.faultory.core.graphics.BuildingActionResolver
import com.faultory.core.graphics.SkinDefinition
import com.faultory.core.graphics.SkinFrameLookup
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.shop.Orientation

/** A belt tile with its clock and action, named once rather than each frame. */
class MapBeltArt(val belt: MapBeltTile) {
    val animationId = "map:belt:${belt.tile.x},${belt.tile.y}"
    val action = SpriteAction.forBeltShape(belt.info.shape).id
}

/**
 * Chooses between art and a shape for what stands on the map: a null region means the caller draws
 * the shape. A locked building and a stopped belt are advanced by no time, so they do not animate.
 */
class MapArt(
    private val definitionLookup: (String) -> SkinDefinition?,
    private val frameLookup: SkinFrameLookup,
    private val productSkins: Map<String, String> = emptyMap()
) {
    fun definition(skinId: String): SkinDefinition? =
        if (DebugFlags.forceShapeRendering) null else definitionLookup(skinId)

    fun product(productId: String): SkinDefinition? = productSkins[productId]?.let(::definition)

    fun building(
        levelId: String,
        skinId: String,
        isLocked: Boolean,
        isWorking: Boolean,
        delta: Float
    ): TextureRegion? = region(
        skinId,
        "map:building:$levelId",
        BuildingActionResolver.actionFor(isLocked, isWorking),
        Orientation.SOUTH,
        if (isLocked) 0f else delta
    )

    fun prop(propId: String, skinId: String, delta: Float): TextureRegion? =
        region(skinId, "map:prop:$propId", SpriteAction.IDLE.id, Orientation.SOUTH, delta)

    fun belt(tile: MapBeltArt, isRunning: Boolean, delta: Float): TextureRegion? {
        val info = tile.belt.info
        return region(info.skinId, tile.animationId, tile.action, info.flow, if (isRunning) delta else 0f)
    }

    private fun region(
        skinId: String,
        animationId: String,
        action: String,
        orientation: Orientation,
        delta: Float
    ): TextureRegion? {
        val definition = definition(skinId) ?: return null
        return frameLookup.region(definition, animationId, action, orientation, delta)
    }
}
