package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.screens.worldview.AllVisible
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.TileCoordinate

/**
 * Floor overlays drawn as shapes over the scenery: belts that have no sprite, wet tiles and grid
 * lines. The ground itself is [TerrainRenderer]'s. World space only - the HUD and bank band
 * backgrounds belong to their own chrome layers, which draw over the world afterwards.
 */
class GridBackgroundRenderer(
    private val shopFloor: ShopFloor,
    private val spriteDrawnBeltTiles: Set<TileCoordinate> = emptySet(),
    private val chromeVisibility: ChromeVisibility = AllVisible
) : ShopFloorLayer {
    override fun drawFill(ctx: ShopFloorRenderContext) {
        val renderer = ctx.shapeRenderer

        renderer.color = ctx.colors { floor.beltFill }
        for (beltTile in shopFloor.grid.beltTiles) {
            if (beltTile in spriteDrawnBeltTiles) continue
            renderer.rect(
                shopFloor.grid.worldXFor(beltTile),
                shopFloor.grid.worldYFor(beltTile),
                GameConfig.tileSize,
                GameConfig.tileSize
            )
        }

        renderer.color = ctx.colors { floor.wetTile }
        for (wetTile in shopFloor.wetTiles.keys) {
            renderer.rect(
                shopFloor.grid.worldXFor(wetTile),
                shopFloor.grid.worldYFor(wetTile),
                GameConfig.tileSize,
                GameConfig.tileSize
            )
        }
    }

    override fun drawLine(ctx: ShopFloorRenderContext) {
        val renderer = ctx.shapeRenderer

        if (chromeVisibility.isVisible(ChromeElement.GRID_LINES)) {
            renderer.color = ctx.colors { floor.gridLine }
            val floor = shopFloor.grid.floor
            val left = floor.x * GameConfig.tileSize
            val right = (floor.maxX + 1) * GameConfig.tileSize
            val bottom = floor.y * GameConfig.tileSize
            val top = (floor.maxY + 1) * GameConfig.tileSize

            for (column in floor.x..floor.maxX + 1) {
                val x = column * GameConfig.tileSize
                renderer.line(x, bottom, x, top)
            }
            for (row in floor.y..floor.maxY + 1) {
                val y = row * GameConfig.tileSize
                renderer.line(left, y, right, y)
            }
        }

        renderer.color = ctx.colors { floor.beltOutline }
        for (beltTile in shopFloor.grid.beltTiles) {
            if (beltTile in spriteDrawnBeltTiles) continue
            renderer.rect(
                shopFloor.grid.worldXFor(beltTile),
                shopFloor.grid.worldYFor(beltTile),
                GameConfig.tileSize,
                GameConfig.tileSize
            )
        }
    }
}
