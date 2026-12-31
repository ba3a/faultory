package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloor

/** Bubbles that rise beside the head of each tipsy worker, over its sprite or its shape. */
class TipsyMarkRenderer(private val shopFloor: ShopFloor) : ShopFloorLayer {
    private var seconds = 0f

    override fun prepare(ctx: ShopFloorRenderContext) {
        seconds = (seconds + ctx.delta) % RISE_SECONDS
    }

    override fun drawFill(ctx: ShopFloorRenderContext) {
        ctx.shapeRenderer.color = ctx.colors { floor.tipsy }
        for (worker in ctx.frame.placedObjects) {
            if (worker !is PlacedShopObject.Worker || !shopFloor.isTipsy(worker.id)) continue
            val position = ctx.frame.renderPositionOf(worker)
            repeat(BUBBLES) { bubble ->
                val risen = (seconds / RISE_SECONDS + bubble.toFloat() / BUBBLES) % 1f
                ctx.shapeRenderer.circle(
                    position.worldX + GameConfig.tileSize * SIDE + bubble * SPREAD,
                    position.worldY + GameConfig.tileSize * (LOWEST + (1f - LOWEST) * risen),
                    RADIUS * (1f - risen / 2f)
                )
            }
        }
    }

    private companion object {
        const val RISE_SECONDS = 1.5f
        const val BUBBLES = 3
        const val RADIUS = 4f
        const val SPREAD = 4f

        /** Shares of a tile: how far right the bubbles are, and where they come up. */
        const val SIDE = 0.65f
        const val LOWEST = 0.7f
    }
}
