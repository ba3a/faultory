package com.faultory.core.screens.factorymap

import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.graphics.InterfaceActionResolver
import com.faultory.core.theme.UiSlot

private const val STAR_POINTS = 5
private const val STAR_INNER = 0.45f
private const val STAR_TOP_DEGREES = 90f
private const val STAR_SLOTS = 3
private const val STAR_SPACING = 2.4f
private const val HALF_TURN_DEGREES = 180f

internal fun ShapeRenderer.rect(bounds: Rectangle) = rect(bounds.x, bounds.y, bounds.width, bounds.height)

/** A frame of [thickness] just outside [bounds]; needs a filled pass. */
internal fun ShapeRenderer.frame(bounds: Rectangle, thickness: Float) {
    val width = bounds.width + 2 * thickness
    rect(bounds.x - thickness, bounds.y - thickness, width, thickness)
    rect(bounds.x - thickness, bounds.y + bounds.height, width, thickness)
    rect(bounds.x - thickness, bounds.y, thickness, bounds.height)
    rect(bounds.x + bounds.width, bounds.y, thickness, bounds.height)
}

private fun ShapeRenderer.star(centerX: Float, centerY: Float, radius: Float) {
    val step = HALF_TURN_DEGREES / STAR_POINTS
    for (index in 0 until STAR_POINTS * 2) {
        val from = STAR_TOP_DEGREES + index * step
        val to = from + step
        val fromRadius = if (index % 2 == 0) radius else radius * STAR_INNER
        val toRadius = if (index % 2 == 0) radius * STAR_INNER else radius
        triangle(
            centerX,
            centerY,
            centerX + MathUtils.cosDeg(from) * fromRadius,
            centerY + MathUtils.sinDeg(from) * fromRadius,
            centerX + MathUtils.cosDeg(to) * toRadius,
            centerY + MathUtils.sinDeg(to) * toRadius
        )
    }
}

/** Three star slots centred on [centerX], the first [earned] of them filled. */
internal fun MapRenderContext.starSlots(earned: Int, centerX: Float, centerY: Float, radius: Float) {
    val spacing = radius * STAR_SPACING
    for (slot in 0 until STAR_SLOTS) {
        val isEarned = slot < earned
        val x = centerX + (slot - 1) * spacing
        art.icon(
            artPen,
            UiSlot.STAR,
            Rectangle(x - radius, centerY - radius, 2 * radius, 2 * radius),
            InterfaceActionResolver.actionFor(isAvailable = isEarned),
            borrowedTint = if (isEarned) null else colors { map.starEmpty }
        ) {
            shapeRenderer.color = colors { if (isEarned) map.starEarned else map.starEmpty }
            shapeRenderer.star(x, centerY, radius)
        }
    }
}
