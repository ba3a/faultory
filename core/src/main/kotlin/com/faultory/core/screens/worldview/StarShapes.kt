package com.faultory.core.screens.worldview

import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.graphics.InterfaceActionResolver
import com.faultory.core.theme.UiSlot

private const val STAR_POINTS = 5
private const val STAR_INNER = 0.45f
private const val STAR_TOP_DEGREES = 90f
private const val HALF_TURN_DEGREES = 180f

/** From a filled pass: a star, or the empty slot of one. */
internal fun InterfaceRenderContext.star(centerX: Float, centerY: Float, radius: Float, isEarned: Boolean) {
    art.icon(
        artPen,
        UiSlot.STAR,
        Rectangle(centerX - radius, centerY - radius, 2 * radius, 2 * radius),
        InterfaceActionResolver.actionFor(isAvailable = isEarned),
        borrowedTint = if (isEarned) null else colors { accents.starEmpty }
    ) {
        shapeRenderer.color = colors { if (isEarned) accents.starEarned else accents.starEmpty }
        shapeRenderer.star(centerX, centerY, radius)
    }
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
