package com.faultory.editor.ui.map

import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.editor.ui.inspector.TileProjection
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

    fun tileAt(x: Float, y: Float): TileCoordinate = TileCoordinate(
        floor((x - originX) / pixelsPerTile).toInt(),
        floor((y - originY) / pixelsPerTile).toInt(),
    )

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
