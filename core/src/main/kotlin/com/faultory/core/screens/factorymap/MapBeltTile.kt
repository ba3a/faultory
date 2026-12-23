package com.faultory.core.screens.factorymap

import com.faultory.core.factorymap.MapBelt
import com.faultory.core.graphics.SkinReferences
import com.faultory.core.shop.BeltTileInfo
import com.faultory.core.shop.BeltTopology
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.tilesThrough

/** One tile of a map belt, with how it is drawn. */
data class MapBeltTile(val beltId: String, val tile: TileCoordinate, val info: BeltTileInfo)

fun mapBeltTiles(belts: List<MapBelt>): List<MapBeltTile> = belts.flatMap { belt ->
    BeltTopology.alongPath(tilesThrough(belt.checkpoints), SkinReferences.beltSkinId(belt.skin))
        .map { (tile, info) -> MapBeltTile(belt.id, tile, info) }
}
