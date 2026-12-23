package com.faultory.editor.ui.canvas

import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import kotlin.math.floor

/** The canvas's pan and zoom. Pixels count from the canvas's lower left corner. */
class CanvasView : TileProjection {
    override var pixelsPerTile = 0f
        private set

    /** The pixel where the tile grid's origin lands. */
    private var originX = 0f
    private var originY = 0f

    override fun x(tileX: Float): Float = originX + tileX * pixelsPerTile

    override fun y(tileY: Float): Float = originY + tileY * pixelsPerTile

    /** The tile under pixel ([x], [y]), counted from [offset] tiles further up and to the right. */
    fun tileAt(x: Float, y: Float, offset: Float = 0f): TileCoordinate = TileCoordinate(
        floor((x - originX) / pixelsPerTile + offset).toInt(),
        floor((y - originY) / pixelsPerTile + offset).toInt(),
    )

    /** Drops the pan and zoom, so the next [fit] sets them. */
    fun forget() {
        pixelsPerTile = 0f
    }

    /** Shows all of [area], centred. */
    fun fit(area: TileRect, width: Float, height: Float) {
        if (area.isEmpty || width <= 0f || height <= 0f) return
        pixelsPerTile = minOf(width / area.width, height / area.height)
        originX = (width - area.width * pixelsPerTile) / 2f - area.x * pixelsPerTile
        originY = (height - area.height * pixelsPerTile) / 2f - area.y * pixelsPerTile
    }

    fun panBy(dx: Float, dy: Float) {
        originX += dx
        originY += dy
    }

    /** Scales by [factor] around pixel ([x], [y]), which stays on the same spot of the map. */
    fun zoomAt(x: Float, y: Float, factor: Float) {
        if (pixelsPerTile <= 0f) return
        val zoomed = (pixelsPerTile * factor).coerceIn(MIN_PIXELS_PER_TILE, MAX_PIXELS_PER_TILE)
        val scale = zoomed / pixelsPerTile
        originX = x - (x - originX) * scale
        originY = y - (y - originY) * scale
        pixelsPerTile = zoomed
    }

    private companion object {
        const val MIN_PIXELS_PER_TILE = 4f
        const val MAX_PIXELS_PER_TILE = 96f
    }
}
