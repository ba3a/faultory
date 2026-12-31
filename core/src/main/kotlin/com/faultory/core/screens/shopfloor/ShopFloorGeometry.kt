package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopProduct
import com.faultory.core.shop.ShopProductState
import com.faultory.core.shop.TileCoordinate

class ShopFloorGeometry(private val shopFloor: ShopFloor) {
    val walkers = WalkerMotion(shopFloor)

    fun renderPositionFor(placedObject: PlacedShopObject): RenderPosition = when (placedObject) {
        is PlacedShopObject.Worker -> walkers.positionOf(placedObject)
        is PlacedShopObject.Machine -> RenderPosition(
            worldX = shopFloor.grid.worldXFor(placedObject.position),
            worldY = shopFloor.grid.worldYFor(placedObject.position)
        )
    }

    fun renderPositionFor(product: ShopProduct): RenderPosition? {
        return when (product.state) {
            ShopProductState.CARRIED -> {
                val holder = holderFor(product) ?: return null
                val anchor = holderAnchorFor(holder)
                when (holder) {
                    // Sprite rendering places this on the holder's `hands` socket instead; the nudge
                    // is only so the shape fallback does not draw the product squarely on the body.
                    is PlacedShopObject.Worker -> RenderPosition(
                        worldX = anchor.worldX + CARRIED_SHAPE_OFFSET,
                        worldY = anchor.worldY + CARRIED_SHAPE_OFFSET
                    )

                    is PlacedShopObject.Machine -> anchor
                }
            }

            ShopProductState.ON_BELT, ShopProductState.ON_FLOOR -> {
                val tile = product.tile ?: return null
                RenderPosition(
                    worldX = shopFloor.grid.worldXFor(tile),
                    worldY = shopFloor.grid.worldYFor(tile)
                )
            }
        }
    }

    fun holderFor(product: ShopProduct): PlacedShopObject? =
        (product.holderObjectId ?: product.carrierWorkerId)?.let(shopFloor::findObjectById)

    /**
     * The tile-space origin anything a holder carries is measured from, before its socket is applied.
     * A worker's tracks their interpolated walk; a machine's is the centre of its footprint.
     */
    fun holderAnchorFor(holder: PlacedShopObject): RenderPosition = when (holder) {
        is PlacedShopObject.Worker -> renderPositionFor(holder)
        is PlacedShopObject.Machine -> machineCenterFor(holder)
    }

    /** The tile-sized box centred on a machine's footprint, where anything it holds is drawn. */
    fun machineCenterFor(machine: PlacedShopObject): RenderPosition = shopFloor.renderCenterOf(machine)

    fun orientationMarkerFor(placedObject: PlacedShopObject): OrientationMarker {
        val centerX: Float
        val centerY: Float
        val length: Float
        if (placedObject is PlacedShopObject.Worker) {
            val renderPosition = renderPositionFor(placedObject)
            centerX = renderPosition.worldX + GameConfig.tileSize / 2f
            centerY = renderPosition.worldY + GameConfig.tileSize / 2f
            length = 10f
        } else {
            val center = shopFloor.footprintCenter(shopFloor.occupiedTilesFor(placedObject))
            centerX = center.worldX
            centerY = center.worldY
            length = 18f
        }

        val tipX: Float
        val tipY: Float
        when (placedObject.orientation) {
            Orientation.NORTH -> {
                tipX = centerX
                tipY = centerY + length
            }

            Orientation.EAST -> {
                tipX = centerX + length
                tipY = centerY
            }

            Orientation.SOUTH -> {
                tipX = centerX
                tipY = centerY - length
            }

            Orientation.WEST -> {
                tipX = centerX - length
                tipY = centerY
            }
        }

        return OrientationMarker(centerX, centerY, tipX, tipY)
    }
}

/** The tile-sized box centred on what [unit] covers. */
internal fun ShopFloor.renderCenterOf(unit: PlacedShopObject): RenderPosition {
    val center = footprintCenter(occupiedTilesFor(unit))
    val half = GameConfig.tileSize / 2f
    return RenderPosition(worldX = center.worldX - half, worldY = center.worldY - half)
}

/**
 * Centroid of the tile centres in [tiles]. A plain sum loop rather than
 * `tiles.map { }.average()` because this runs per machine, twice, every rendered frame.
 */
private fun ShopFloor.footprintCenter(tiles: Set<TileCoordinate>): RenderPosition {
    if (tiles.isEmpty()) return RenderPosition(0f, 0f)
    var sumX = 0f
    var sumY = 0f
    for (tile in tiles) {
        sumX += grid.worldXFor(tile)
        sumY += grid.worldYFor(tile)
    }
    val half = GameConfig.tileSize / 2f
    return RenderPosition(worldX = sumX / tiles.size + half, worldY = sumY / tiles.size + half)
}

private const val CARRIED_SHAPE_OFFSET = 8f

data class RenderPosition(
    val worldX: Float,
    val worldY: Float
)

data class OrientationMarker(
    val centerX: Float,
    val centerY: Float,
    val tipX: Float,
    val tipY: Float
)
