package com.faultory.editor.ui.inspector

/**
 * Where points of the tile grid land in a preview. Tile coordinates are continuous: `(tileX, tileY)`
 * is a point measured in tiles.
 */
interface TileProjection {
    val pixelsPerTile: Float

    fun x(tileX: Float): Float

    fun y(tileY: Float): Float
}
