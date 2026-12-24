package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.theme.UiSlot
import com.faultory.core.tutorial.HintGesture
import com.faultory.core.tutorial.HintStep
import kotlin.math.PI
import kotlin.math.cos

/** Draws [HintOverlay.layout] in the chrome view. The mouse is shapes; the pointer and the line box may take art. */
class HintRenderer(private val overlay: HintOverlay) : ShopFloorLayer {
    override fun drawFill(ctx: ShopFloorRenderContext) {
        val layout = overlay.layout ?: return
        val renderer = ctx.shapeRenderer
        layout.arrows.forEach { drawArrow(ctx, it) }
        renderer.color = ctx.colors { hints.accent }
        layout.icon?.let { drawMouseButtons(renderer, it) }
        layout.line?.let {
            ctx.art.box(ctx.artPen, UiSlot.PANEL, it.box) {
                renderer.color = ctx.colors { hints.box }
                renderer.rect(it.box.x, it.box.y, it.box.width, it.box.height)
            }
        }
    }

    override fun drawLine(ctx: ShopFloorRenderContext) {
        val layout = overlay.layout ?: return
        val renderer = ctx.shapeRenderer
        val swell = if (layout.step >= HintStep.PULSE) wave() * PULSE_REACH else 0f
        for (target in layout.highlights) {
            renderer.color = ctx.colors { hints.accent }
            outline(renderer, target, INNER_GLOW + swell)
            renderer.color = ctx.colors { hints.softAccent }
            outline(renderer, target, OUTER_GLOW + swell)
        }
        renderer.color = ctx.colors { hints.outline }
        layout.icon?.let { drawIconOutline(renderer, it) }
        layout.line?.let { line ->
            ctx.art.outline(UiSlot.PANEL) { outline(renderer, line.box, 0f) }
            val cross = line.close
            renderer.line(cross.x + CROSS_INSET, cross.y + CROSS_INSET, right(cross), top(cross))
            renderer.line(cross.x + CROSS_INSET, top(cross), right(cross), cross.y + CROSS_INSET)
        }
    }

    override fun drawText(ctx: ShopFloorRenderContext) {
        val layout = overlay.layout ?: return
        ctx.font.color = ctx.colors { hints.text }
        layout.line?.let { line ->
            ctx.hintLayout.setText(ctx.font, line.text)
            ctx.font.draw(
                ctx.spriteBatch,
                ctx.hintLayout,
                line.box.x + HintLayout.TEXT_INSET,
                line.box.y + (line.box.height + ctx.hintLayout.height) / 2f
            )
        }
        layout.icon?.controlClick?.key?.let { key ->
            ctx.hintLayout.setText(ctx.font, CONTROL_KEY_LABEL)
            ctx.font.draw(
                ctx.spriteBatch,
                ctx.hintLayout,
                key.x + (key.width - ctx.hintLayout.width) / 2f,
                key.y + (key.height + ctx.hintLayout.height) / 2f
            )
        }
    }

    /** 0..1, slowly. */
    private fun wave(): Float =
        (1f - cos(overlay.animationSeconds / PULSE_SECONDS * 2f * PI.toFloat())) / 2f

    private fun outline(renderer: ShapeRenderer, target: Rectangle, grow: Float) {
        renderer.rect(target.x - grow, target.y - grow, target.width + grow * 2f, target.height + grow * 2f)
    }

    private fun drawArrow(ctx: ShopFloorRenderContext, arrow: HintArrow) {
        val renderer = ctx.shapeRenderer
        val bob = wave() * PULSE_REACH
        val tipX = arrow.tipX - arrow.directionX * bob
        val tipY = arrow.tipY - arrow.directionY * bob
        val baseX = tipX - arrow.directionX * HintArrow.LENGTH
        val baseY = tipY - arrow.directionY * HintArrow.LENGTH
        val sideX = -arrow.directionY * HintArrow.LENGTH / 2f
        val sideY = arrow.directionX * HintArrow.LENGTH / 2f
        val area = HintArrow(tipX, tipY, arrow.directionX, arrow.directionY).bounds
        val degrees = MathUtils.atan2(arrow.directionY, arrow.directionX) * MathUtils.radiansToDegrees - ART_DEGREES
        ctx.art.icon(ctx.artPen, UiSlot.HINT_POINTER, area, degrees = degrees) {
            renderer.color = ctx.colors { hints.accent }
            renderer.triangle(tipX, tipY, baseX + sideX, baseY + sideY, baseX - sideX, baseY - sideY)
        }
    }

    /** The pressed button: the right half for a right-click, else the left. Control-click presses the left. */
    private fun drawMouseButtons(renderer: ShapeRenderer, icon: HintIcon) {
        fillButton(renderer, icon.mouse, isRight = icon.gesture == HintGesture.RIGHT_CLICK)
        icon.controlClick?.let { fillButton(renderer, it.mouse, isRight = false) }
    }

    private fun fillButton(renderer: ShapeRenderer, mouse: Rectangle, isRight: Boolean) {
        val half = mouse.width / 2f
        val x = if (isRight) mouse.x + half else mouse.x
        renderer.rect(x, mouse.y + mouse.height / 2f, half, mouse.height / 2f)
    }

    private fun outlineMouse(renderer: ShapeRenderer, mouse: Rectangle) {
        val middleX = mouse.x + mouse.width / 2f
        val middleY = mouse.y + mouse.height / 2f
        outline(renderer, mouse, 0f)
        renderer.line(mouse.x, middleY, mouse.x + mouse.width, middleY)
        renderer.line(middleX, middleY, middleX, mouse.y + mouse.height)
    }

    private fun drawIconOutline(renderer: ShapeRenderer, icon: HintIcon) {
        val mouse = icon.mouse
        val middleY = mouse.y + mouse.height / 2f
        outlineMouse(renderer, mouse)
        icon.controlClick?.let { (key, controlMouse) ->
            // A slash sets the two ways apart: right-click, or Control and left-click.
            val slashX = (mouse.x + mouse.width + key.x) / 2f
            renderer.line(slashX - SLASH_SLANT, mouse.y, slashX + SLASH_SLANT, mouse.y + mouse.height)
            outline(renderer, key, 0f)
            outlineMouse(renderer, controlMouse)
        }
        if (icon.gesture == HintGesture.DRAG) {
            val from = mouse.x + mouse.width + DRAG_GAP
            val to = from + DRAG_LENGTH
            renderer.line(from, middleY, to, middleY)
            renderer.line(to, middleY, to - DRAG_HEAD, middleY + DRAG_HEAD)
            renderer.line(to, middleY, to - DRAG_HEAD, middleY - DRAG_HEAD)
        }
    }

    private fun right(cross: Rectangle): Float = cross.x + cross.width - CROSS_INSET

    private fun top(cross: Rectangle): Float = cross.y + cross.height - CROSS_INSET

    private companion object {
        const val CONTROL_KEY_LABEL = "ctrl"
        /** Pointer art points down. */
        const val ART_DEGREES = -90f
        const val PULSE_SECONDS = 1.8f
        const val PULSE_REACH = 5f
        const val INNER_GLOW = 2f
        const val OUTER_GLOW = 5f
        const val CROSS_INSET = 4f
        const val SLASH_SLANT = 5f
        const val DRAG_GAP = 3f
        const val DRAG_LENGTH = 12f
        const val DRAG_HEAD = 4f
    }
}
