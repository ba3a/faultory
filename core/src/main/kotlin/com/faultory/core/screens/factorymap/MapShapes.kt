package com.faultory.core.screens.factorymap

import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.screens.worldview.star

private const val STAR_SLOTS = 3
private const val STAR_SPACING = 2.4f

internal fun ShapeRenderer.rect(bounds: Rectangle) = rect(bounds.x, bounds.y, bounds.width, bounds.height)

/** A frame of [thickness] just outside [bounds]; needs a filled pass. */
internal fun ShapeRenderer.frame(bounds: Rectangle, thickness: Float) {
    val width = bounds.width + 2 * thickness
    rect(bounds.x - thickness, bounds.y - thickness, width, thickness)
    rect(bounds.x - thickness, bounds.y + bounds.height, width, thickness)
    rect(bounds.x - thickness, bounds.y, thickness, bounds.height)
    rect(bounds.x + bounds.width, bounds.y, thickness, bounds.height)
}

/** Three star slots centred on [centerX], the first [earned] of them filled. */
internal fun MapRenderContext.starSlots(earned: Int, centerX: Float, centerY: Float, radius: Float) {
    val spacing = radius * STAR_SPACING
    for (slot in 0 until STAR_SLOTS) {
        star(centerX + (slot - 1) * spacing, centerY, radius, isEarned = slot < earned)
    }
}
