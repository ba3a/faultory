package com.faultory.editor.ui.map

import com.faultory.core.factorymap.MapProp
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import kotlin.math.ceil

/** The tiles a prop covers, part tiles included. */
val MapProp.area: TileRect
    get() = TileRect(position.x, position.y, ceil(size.width).toInt(), ceil(size.height).toInt())

/** The smallest rect holding both tiles. */
fun spanning(first: TileCoordinate, second: TileCoordinate): TileRect = TileRect(
    x = minOf(first.x, second.x),
    y = minOf(first.y, second.y),
    width = maxOf(first.x, second.x) - minOf(first.x, second.x) + 1,
    height = maxOf(first.y, second.y) - minOf(first.y, second.y) + 1,
)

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
