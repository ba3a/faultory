package com.faultory.editor.ui.canvas

import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect

/** The smallest rect holding both tiles. */
fun spanning(first: TileCoordinate, second: TileCoordinate): TileRect = TileRect(
    x = minOf(first.x, second.x),
    y = minOf(first.y, second.y),
    width = maxOf(first.x, second.x) - minOf(first.x, second.x) + 1,
    height = maxOf(first.y, second.y) - minOf(first.y, second.y) + 1,
)

/** The smallest rect holding both rects. */
fun TileRect.union(other: TileRect): TileRect = spanning(
    TileCoordinate(minOf(x, other.x), minOf(y, other.y)),
    TileCoordinate(maxOf(maxX, other.maxX), maxOf(maxY, other.maxY)),
)

/** This rect, moved as far as the pointer went. */
fun TileRect.movedBy(from: TileCoordinate, to: TileCoordinate): TileRect =
    copy(x = x + to.x - from.x, y = y + to.y - from.y)

/** A drag of [rect] by [from]: the border resizes it, the inside moves it. Null when [from] misses it. */
fun dragRect(rect: TileRect, from: TileCoordinate, store: (TileRect) -> Unit): Drag? {
    if (from !in rect) return null
    val grab = RectGrab.of(rect, from)
    return Drag({ to -> store(if (grab.isInside) rect.movedBy(from, to) else grab.resize(rect, to)) })
}

/** The edges a press takes hold of: -1 the left or lower one, 1 the right or upper one, 0 neither. */
data class RectGrab(val horizontal: Int, val vertical: Int) {
    val isInside: Boolean get() = horizontal == 0 && vertical == 0

    /** [rect] with the held edges at [tile], never smaller than one tile. */
    fun resize(rect: TileRect, tile: TileCoordinate): TileRect {
        val left = if (horizontal < 0) minOf(tile.x, rect.maxX) else rect.x
        val right = if (horizontal > 0) maxOf(tile.x, rect.x) else rect.maxX
        val bottom = if (vertical < 0) minOf(tile.y, rect.maxY) else rect.y
        val top = if (vertical > 0) maxOf(tile.y, rect.y) else rect.maxY
        return TileRect(left, bottom, right - left + 1, top - bottom + 1)
    }

    companion object {
        /** The border tiles of [rect] that [tile] is on; the upper and right ones win on a thin rect. */
        fun of(rect: TileRect, tile: TileCoordinate) = RectGrab(
            horizontal = if (tile.x >= rect.maxX) 1 else if (tile.x <= rect.x) -1 else 0,
            vertical = if (tile.y >= rect.maxY) 1 else if (tile.y <= rect.y) -1 else 0,
        )
    }
}
