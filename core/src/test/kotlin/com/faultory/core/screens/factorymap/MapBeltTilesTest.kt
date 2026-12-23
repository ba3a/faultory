package com.faultory.core.screens.factorymap

import com.faultory.core.assets.AssetPaths
import com.faultory.core.factorymap.MapBelt
import com.faultory.core.shop.BeltTileShape
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.TileCoordinate
import kotlin.test.Test
import kotlin.test.assertEquals

class MapBeltTilesTest {
    private val corner = listOf(TileCoordinate(1, 1), TileCoordinate(3, 1), TileCoordinate(3, 2))

    @Test
    fun `a map belt's tiles carry the flow and shape the belt actions are picked by`() {
        val tiles = mapBeltTiles(listOf(MapBelt("supply", "a", "b", corner)))

        assertEquals(
            listOf(BeltTileShape.START, BeltTileShape.STRAIGHT, BeltTileShape.TURN_CCW, BeltTileShape.END),
            tiles.map { it.info.shape }
        )
        assertEquals(
            listOf(Orientation.EAST, Orientation.EAST, Orientation.NORTH, Orientation.NORTH),
            tiles.map { it.info.flow }
        )
        assertEquals(setOf("supply"), tiles.map { it.beltId }.toSet())
    }

    @Test
    fun `a belt draws its own skin, and the shared default without one`() {
        val tiles = mapBeltTiles(
            listOf(MapBelt("plain", "a", "b", corner), MapBelt("brass", "a", "c", corner, skin = "belt_brass"))
        )

        assertEquals(listOf(AssetPaths.defaultBeltSkin, "belt_brass"), tiles.map { it.info.skinId }.distinct())
    }
}
