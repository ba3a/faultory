package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.motion.progressOf
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The cracks over a broken machine, the progress of its repair, and the tool that swings over
 * whoever breaks one. Over the sprite or the shape. The cracks and the tool belong to the world; the
 * progress is interface, so [visibility] can hide it.
 */
class BreakageRenderer(
    private val shopFloor: ShopFloor,
    private val visibility: ChromeVisibility
) : ShopFloorLayer {
    private var seconds = 0f

    override fun prepare(ctx: ShopFloorRenderContext) {
        seconds = (seconds + ctx.delta) % SWING_SECONDS
    }

    override fun drawFill(ctx: ShopFloorRenderContext) {
        for (placedObject in ctx.frame.placedObjects) {
            when (placedObject) {
                is PlacedShopObject.Machine -> if (placedObject.isBroken) drawBroken(ctx, placedObject)
                is PlacedShopObject.Worker -> if (shopFloor.isBreaking(placedObject.id)) drawTool(ctx, placedObject)
            }
        }
    }

    private fun drawBroken(ctx: ShopFloorRenderContext, machine: PlacedShopObject.Machine) {
        val renderer = ctx.shapeRenderer
        val tileSize = GameConfig.tileSize
        renderer.color = ctx.colors { machines.broken }
        for (tile in shopFloor.occupiedTilesFor(machine)) {
            val x = shopFloor.grid.worldXFor(tile)
            val y = shopFloor.grid.worldYFor(tile)
            CRACK.zipWithNext { (fromX, fromY), (toX, toY) ->
                renderer.rectLine(
                    x + fromX * tileSize, y + fromY * tileSize, x + toX * tileSize, y + toY * tileSize, CRACK_WIDTH
                )
            }
        }
        val progress = repairProgressOf(machine) ?: return
        val x = shopFloor.grid.worldXFor(machine.position)
        val y = shopFloor.grid.worldYFor(machine.position)
        renderer.color = ctx.colors { machines.repair }
        renderer.rect(x, y, tileSize * progress, BAR_HEIGHT)
    }

    /** How much of its repair is done, from 0 to 1, or null if there is none to show. */
    internal fun repairProgressOf(machine: PlacedShopObject.Machine): Float? {
        if (!visibility.isVisible(ChromeElement.REPAIR_PROGRESS)) return null
        val left = machine.repairSeconds ?: return null
        val total = shopFloor.blueprint.floorTuning.repairSeconds
        return progressOf(total - left, total)
    }

    private fun drawTool(ctx: ShopFloorRenderContext, worker: PlacedShopObject.Worker) {
        val renderer = ctx.shapeRenderer
        val tileSize = GameConfig.tileSize
        val position = ctx.frame.renderPositionOf(worker)
        val handX = position.worldX + tileSize * HAND_X
        val handY = position.worldY + tileSize * HAND_Y
        val angle = PI.toFloat() / 2f * (1f - abs(sin(PI.toFloat() * seconds / SWING_SECONDS)))
        val headX = handX + cos(angle) * tileSize * HANDLE_LENGTH
        val headY = handY + sin(angle) * tileSize * HANDLE_LENGTH
        renderer.color = ctx.colors { workers.tool }
        renderer.rectLine(handX, handY, headX, headY, HANDLE_WIDTH)
        renderer.circle(headX, headY, HEAD_RADIUS)
    }

    private companion object {
        const val SWING_SECONDS = 0.8f

        /** From the lower left to the upper right, in shares of a tile. */
        val CRACK = listOf(0.15f to 0.2f, 0.4f to 0.45f, 0.35f to 0.6f, 0.65f to 0.55f, 0.85f to 0.85f)
        const val CRACK_WIDTH = 4f
        const val BAR_HEIGHT = 5f

        /** Shares of a tile. */
        const val HAND_X = 0.6f
        const val HAND_Y = 0.5f
        const val HANDLE_LENGTH = 0.4f
        const val HANDLE_WIDTH = 3f
        const val HEAD_RADIUS = 5f
    }
}
