package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloor

class PlacementPreviewRenderer(
    private val shopFloor: ShopFloor,
    private val geometry: ShopFloorGeometry,
    private val placement: PlacementController,
    private val hoverState: HoverState
) : ShopFloorLayer {
    override fun drawFill(ctx: ShopFloorRenderContext) {
        val renderer = ctx.shapeRenderer
        val previewTile = hoverState.hoveredTile ?: return
        val previewObject = placement.previewPlacementObject(previewTile) ?: return
        renderer.color = ctx.colors {
            if (shopFloor.canPlaceObject(previewObject)) floor.previewValid else floor.previewInvalid
        }
        for (tile in shopFloor.occupiedTilesFor(previewObject)) {
            renderer.rect(shopFloor.grid.worldXFor(tile), shopFloor.grid.worldYFor(tile), GameConfig.tileSize, GameConfig.tileSize)
        }
    }

    override fun drawLine(ctx: ShopFloorRenderContext) {
        val renderer = ctx.shapeRenderer
        val previewTile = hoverState.hoveredTile ?: return
        val previewObject = placement.previewPlacementObject(previewTile) ?: return
        renderer.color = ctx.colors {
            if (shopFloor.canPlaceObject(previewObject)) accents.highlight else floor.previewInvalidBorder
        }
        for (tile in shopFloor.occupiedTilesFor(previewObject)) {
            renderer.rect(shopFloor.grid.worldXFor(tile) + 1f, shopFloor.grid.worldYFor(tile) + 1f, GameConfig.tileSize - 2f, GameConfig.tileSize - 2f)
        }
        drawOrientationMarker(ctx, previewObject)
    }

    private fun drawOrientationMarker(ctx: ShopFloorRenderContext, placedObject: PlacedShopObject) {
        val renderer = ctx.shapeRenderer
        val marker = geometry.orientationMarkerFor(placedObject)
        renderer.color = when (placedObject) {
            is PlacedShopObject.Worker -> ctx.colors { floor.orientationWorker }
            is PlacedShopObject.Machine -> ctx.colors { floor.orientationMachine }
        }
        renderer.line(marker.centerX, marker.centerY, marker.tipX, marker.tipY)

        val wingLength = 4f
        when (placedObject.orientation) {
            Orientation.NORTH, Orientation.SOUTH -> {
                renderer.line(marker.tipX - wingLength, marker.tipY, marker.tipX + wingLength, marker.tipY)
            }
            Orientation.EAST, Orientation.WEST -> {
                renderer.line(marker.tipX, marker.tipY - wingLength, marker.tipX, marker.tipY + wingLength)
            }
        }
    }
}
