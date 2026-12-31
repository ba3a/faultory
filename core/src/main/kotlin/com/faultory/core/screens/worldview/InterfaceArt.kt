package com.faultory.core.screens.worldview

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.graphics.ArtFrame
import com.faultory.core.graphics.ArtSource
import com.faultory.core.graphics.NinePatchLayout
import com.faultory.core.graphics.NinePatchPiece
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.theme.UiSlot
import com.faultory.core.theme.UiTheme

/**
 * Decides for each interface part whether art or today's shape draws it. Every renderer goes through
 * here. Art never changes an area, so hit tests do not know of it.
 */
class InterfaceArt(
    private val art: UiTheme.Art = UiTheme.Art(),
    private val source: ArtSource = ArtSource { _, _, _ -> null }
) {
    private var elapsed = 0f

    fun update(delta: Float) {
        elapsed += delta.coerceAtLeast(0f)
    }

    private fun frameOf(slot: UiSlot, action: String): ArtFrame? =
        slot.skin(art)?.let { source.frame(it, action, elapsed) }

    /**
     * From a filled pass: the art of [slot] over [area], or [shape]. [mark] frames the art in the
     * colour of a state that the shape shows by colour.
     */
    fun box(
        pen: ArtPen,
        slot: UiSlot,
        area: Rectangle,
        action: String = SpriteAction.IDLE.id,
        mark: Color? = null,
        shape: () -> Unit
    ) {
        val frame = frameOf(slot, action) ?: return shape()
        val insets = slot.insets(art)
        val pieces = if (insets == null) {
            listOf(whole(frame, area))
        } else {
            NinePatchLayout.pieces(frame.width, frame.height, insets, area)
        }
        pen.draw(frame, pieces, 0f, null)
        if (mark != null) pen.frame(area, MARK_THICKNESS, mark)
    }

    /**
     * From a filled pass: a small sign, stretched over [area] and turned [degrees], or [shape].
     * [borrowedTint] colours art that was not authored for [action].
     */
    fun icon(
        pen: ArtPen,
        slot: UiSlot,
        area: Rectangle,
        action: String = SpriteAction.IDLE.id,
        borrowedTint: Color? = null,
        degrees: Float = 0f,
        shape: () -> Unit
    ) {
        val frame = frameOf(slot, action) ?: return shape()
        pen.draw(frame, listOf(whole(frame, area)), degrees, borrowedTint?.takeIf { frame.action != action })
    }

    /** From a filled pass: the filled part of a bar, whose art always takes the bar's own colour, or [shape]. */
    fun fill(pen: ArtPen, area: Rectangle, tint: Color, shape: () -> Unit) {
        val frame = frameOf(UiSlot.METER_FILL, SpriteAction.IDLE.id) ?: return shape()
        pen.draw(frame, listOf(whole(frame, area)), 0f, tint)
    }

    /** From a line pass: the border of a part, which its art replaces. */
    fun outline(slot: UiSlot, action: String = SpriteAction.IDLE.id, shape: () -> Unit) {
        if (frameOf(slot, action) == null) shape()
    }

    private fun whole(frame: ArtFrame, area: Rectangle) =
        NinePatchPiece(0, 0, frame.width, frame.height, area.x, area.y, area.width, area.height)

    private companion object {
        const val MARK_THICKNESS = 3f
    }
}
