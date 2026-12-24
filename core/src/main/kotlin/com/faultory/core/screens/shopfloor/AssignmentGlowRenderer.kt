package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.faultory.core.config.GameConfig
import com.faultory.core.shop.AssignmentTarget
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.TileCoordinate

/** A steady, quiet outline around every target in [AssignmentGlow]. */
class AssignmentGlowRenderer(
    private val shopFloor: ShopFloor,
    private val glow: AssignmentGlow
) : ShopFloorLayer {
    override fun drawLine(ctx: ShopFloorRenderContext) {
        val renderer = ctx.shapeRenderer
        renderer.color = ctx.colors { floor.assignmentGlow }
        for (target in glow.targets) {
            when (target) {
                is AssignmentTarget.Machine -> shopFloor.findObjectById(target.machineId)
                    ?.let(shopFloor::occupiedTilesFor)
                    ?.forEach { outline(renderer, it) }

                is AssignmentTarget.QaPost -> outline(renderer, target.tile)
            }
        }
    }

    private fun outline(renderer: ShapeRenderer, tile: TileCoordinate) {
        renderer.rect(
            shopFloor.grid.worldXFor(tile) + 1f,
            shopFloor.grid.worldYFor(tile) + 1f,
            GameConfig.tileSize - 2f,
            GameConfig.tileSize - 2f
        )
    }
}
