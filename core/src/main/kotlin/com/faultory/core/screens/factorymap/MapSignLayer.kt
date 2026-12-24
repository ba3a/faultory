package com.faultory.core.screens.factorymap

import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.screens.worldview.RenderLayer
import com.faultory.core.theme.UiSlot

enum class MapSign { LOCK, STAR_SLOTS, MARKER, PULSING_OUTLINE, IN_PROGRESS }

/** The signs a level's building carries. */
fun signsOf(card: LevelCard): Set<MapSign> {
    if (card.isLocked) return setOf(MapSign.LOCK)
    return buildSet {
        add(MapSign.STAR_SLOTS)
        if (card.isRecommended) {
            add(MapSign.PULSING_OUTLINE)
            add(MapSign.MARKER)
        }
        if (card.hasUnfinishedShift) add(MapSign.IN_PROGRESS)
    }
}

/**
 * What tells a building's status apart without colour: a lock, star slots, the recommended
 * building's marker and pulsing outline, and the in-progress sign. Drawn over every building.
 */
class MapSignLayer(
    private val layout: MapLayout,
    private val controller: FactoryMapController,
    private val returnScene: ReturnScene
) : RenderLayer<MapRenderContext> {
    override fun drawFill(ctx: MapRenderContext) {
        for (box in layout.buildings) {
            val card = controller.levelCard(box.levelId)?.let(returnScene::shown) ?: continue
            val bounds = box.bounds
            val top = bounds.y + bounds.height
            for (sign in signsOf(card)) {
                when (sign) {
                    MapSign.LOCK -> drawLock(ctx, bounds.centerX(), bounds.centerY())
                    MapSign.STAR_SLOTS ->
                        ctx.starSlots(card.stars, bounds.centerX(), top + STAR_LIFT, STAR_RADIUS)

                    MapSign.PULSING_OUTLINE -> drawPulsingOutline(ctx, bounds)
                    MapSign.MARKER -> drawMarker(ctx, bounds)
                    MapSign.IN_PROGRESS -> drawProgressSign(ctx, bounds.x + bounds.width - SIGN, top - SIGN)
                }
            }
        }
    }

    private fun pulse(): Float = (1f + MathUtils.sin(controller.clockSeconds * PULSE_RADIANS_PER_SECOND)) / 2f

    private fun drawPulsingOutline(ctx: MapRenderContext, bounds: Rectangle) {
        ctx.shapeRenderer.color = ctx.colors { map.recommended }
        ctx.shapeRenderer.frame(bounds, OUTLINE + pulse() * PULSE_GROWTH)
    }

    private fun drawMarker(ctx: MapRenderContext, bounds: Rectangle) {
        val x = bounds.centerX()
        val tip = bounds.y + bounds.height + MARKER_LIFT + pulse() * PULSE_GROWTH
        ctx.art.icon(ctx.artPen, UiSlot.MAP_MARKER, Rectangle(x - MARKER, tip, 2 * MARKER, MARKER)) {
            ctx.shapeRenderer.color = ctx.colors { map.recommended }
            ctx.shapeRenderer.triangle(x, tip, x - MARKER, tip + MARKER, x + MARKER, tip + MARKER)
        }
    }

    private fun drawLock(ctx: MapRenderContext, x: Float, y: Float) {
        val plate = LOCK * PLATE_RADIUS
        ctx.art.icon(ctx.artPen, UiSlot.LOCK, Rectangle(x - plate, y - plate, 2 * plate, 2 * plate)) {
            drawPadlock(ctx, x, y)
        }
    }

    /** A padlock on a dark plate. */
    private fun drawPadlock(ctx: MapRenderContext, x: Float, y: Float) {
        val shapes = ctx.shapeRenderer
        shapes.color = ctx.colors { map.sign }
        shapes.circle(x, y, LOCK * PLATE_RADIUS)
        shapes.color = ctx.colors { map.signMark }
        for (part in LOCK_PARTS) {
            shapes.rect(x + part.x * LOCK, y + part.y * LOCK, part.width * LOCK, part.height * LOCK)
        }
        shapes.color = ctx.colors { map.sign }
        shapes.circle(x, y - LOCK * KEYHOLE_DROP, LOCK * KEYHOLE_RADIUS)
    }

    /** A board with three dots: work going on. */
    private fun drawProgressSign(ctx: MapRenderContext, x: Float, y: Float) {
        val shapes = ctx.shapeRenderer
        shapes.color = ctx.colors { map.progressSign }
        shapes.rect(x - SIGN, y, SIGN * 2, SIGN)
        shapes.color = ctx.colors { map.sign }
        for (dot in -1..1) {
            shapes.circle(x + dot * SIGN * DOT_SPACING, y + SIGN / 2, SIGN * DOT_RADIUS)
        }
    }

    private companion object {
        const val STAR_RADIUS = 14f
        const val STAR_LIFT = 20f
        const val OUTLINE = 4f
        const val PULSE_GROWTH = 6f
        const val PULSE_RADIANS_PER_SECOND = 5f
        const val MARKER = 18f
        const val MARKER_LIFT = 44f
        const val SIGN = 26f
        const val LOCK = 20f
        const val PLATE_RADIUS = 1.6f
        const val KEYHOLE_DROP = 0.3f
        const val KEYHOLE_RADIUS = 0.2f
        const val DOT_SPACING = 0.55f
        const val DOT_RADIUS = 0.16f

        /** The body, the two posts of the shackle and its bar, in units of [LOCK]. */
        val LOCK_PARTS = listOf(
            Rectangle(-0.8f, -0.9f, 1.6f, 1.2f),
            Rectangle(-0.6f, 0.3f, 0.25f, 0.7f),
            Rectangle(0.35f, 0.3f, 0.25f, 0.7f),
            Rectangle(-0.6f, 0.8f, 1.2f, 0.25f)
        )
    }
}

/** The solid outline round what is hovered or selected, whatever its status. */
class MapHighlightLayer(
    private val layout: MapLayout,
    private val controller: FactoryMapController
) : RenderLayer<MapRenderContext> {
    override fun drawFill(ctx: MapRenderContext) {
        ctx.shapeRenderer.color = ctx.colors { map.highlight }
        val selected = controller.selectedLevelId
        selected?.let { frame(ctx, it) }
        val hovered = (controller.hovered as? MapTarget.Level)?.levelId
        if (hovered != selected) hovered?.let { frame(ctx, it) }
    }

    private fun frame(ctx: MapRenderContext, levelId: String) {
        layout.building(levelId)?.let { ctx.shapeRenderer.frame(it.bounds, OUTLINE) }
    }

    private companion object {
        const val OUTLINE = 5f
    }
}
