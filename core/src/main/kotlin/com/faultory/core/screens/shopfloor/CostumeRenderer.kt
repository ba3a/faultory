package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.shop.PlacedShopObject

/** The robot head that a worker in a costume wears, over their sprite or their shape. */
class CostumeRenderer : ShopFloorLayer {
    override fun drawFill(ctx: ShopFloorRenderContext) {
        for (worker in ctx.frame.placedObjects) {
            if (worker !is PlacedShopObject.Worker || worker.costumeId == null) continue
            val position = ctx.frame.renderPositionOf(worker)
            val centerX = position.worldX + GameConfig.tileSize / 2f
            val bottom = position.worldY + GameConfig.tileSize * HEAD_BOTTOM
            val size = GameConfig.tileSize * HEAD_SIZE
            val detail = size * DETAIL_SIZE
            val renderer = ctx.shapeRenderer
            renderer.color = ctx.colors { workers.costume }
            renderer.rect(centerX - size / 2f, bottom, size, size)
            renderer.rect(centerX - detail * ANTENNA_WIDTH / 2f, bottom + size, detail * ANTENNA_WIDTH, detail)
            renderer.color = ctx.colors { workers.costumeDetail }
            renderer.circle(centerX, bottom + size + detail, detail / 2f)
            for (side in listOf(-1f, 1f)) {
                renderer.rect(centerX + side * detail - detail / 2f, bottom + size * EYE_HEIGHT, detail, detail)
            }
        }
    }

    private companion object {
        /** Shares of a tile. */
        const val HEAD_BOTTOM = 0.5f
        const val HEAD_SIZE = 0.5f

        /** Shares of the head. */
        const val DETAIL_SIZE = 0.25f
        const val EYE_HEIGHT = 0.45f

        /** Share of a detail. */
        const val ANTENNA_WIDTH = 0.5f
    }
}
