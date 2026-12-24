package com.faultory.core.graphics

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.theme.UiTheme

/** A part of a frame and where it goes. The source counts from the frame's top left corner. */
data class NinePatchPiece(
    val sourceX: Int,
    val sourceY: Int,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float
)

/**
 * Cuts a frame into nine pieces: the corners keep their size, the edges and the middle stretch. An
 * area smaller than the corners shrinks them in proportion.
 */
object NinePatchLayout {
    private class Span(val source: Int, val sourceSize: Int, val start: Float, val size: Float)

    fun pieces(sourceWidth: Int, sourceHeight: Int, insets: UiTheme.Insets, area: Rectangle): List<NinePatchPiece> {
        val columns = spans(sourceWidth, insets.left, insets.right, area.width)
        // Measured from the area's top, as the source rows are.
        val rows = spans(sourceHeight, insets.top, insets.bottom, area.height)
        return rows.flatMap { row ->
            columns.map { column ->
                NinePatchPiece(
                    sourceX = column.source,
                    sourceY = row.source,
                    sourceWidth = column.sourceSize,
                    sourceHeight = row.sourceSize,
                    x = area.x + column.start,
                    y = area.y + area.height - row.start - row.size,
                    width = column.size,
                    height = row.size
                )
            }
        }
    }

    private fun spans(source: Int, first: Int, last: Int, length: Float): List<Span> {
        val head = first.coerceIn(0, source)
        val tail = last.coerceIn(0, source - head)
        val scale = if (head + tail > length) length / (head + tail) else 1f
        val headSize = head * scale
        val tailSize = tail * scale
        return listOf(
            Span(0, head, 0f, headSize),
            Span(head, source - head - tail, headSize, length - headSize - tailSize),
            Span(source - tail, tail, length - tailSize, tailSize)
        ).filter { it.sourceSize > 0 && it.size > 0f }
    }
}
