package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.faultory.core.config.GameConfig
import com.faultory.core.screens.worldview.AllVisible
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopProduct
import com.faultory.core.shop.ShopProductState

class PlacedObjectRenderer(
    private val shopFloor: ShopFloor,
    private val catalogLookup: CatalogLookup,
    private val geometry: ShopFloorGeometry,
    private val workerAssignment: WorkerAssignmentController,
    private val failureBlink: FailureBlinkController,
    private val hoverState: HoverState,
    private val spriteDrawnIds: Set<String> = emptySet(),
    private val spriteDrawnProductIds: Set<String> = emptySet(),
    private val chromeVisibility: ChromeVisibility = AllVisible
) : ShopFloorLayer {
    override fun drawFill(ctx: ShopFloorRenderContext) {
        val renderer = ctx.shapeRenderer
        val frame = ctx.frame
        for (placedObject in frame.placedObjects) {
            if (placedObject.id in spriteDrawnIds) continue
            drawPlacedObjectFill(ctx, frame, placedObject)
        }
        for (product in frame.activeProducts) {
            if (product.id in spriteDrawnProductIds) continue
            drawProductFill(ctx, frame, product)
        }
    }

    override fun drawLine(ctx: ShopFloorRenderContext) {
        val renderer = ctx.shapeRenderer
        val frame = ctx.frame
        val showOrientationMarkers = chromeVisibility.isVisible(ChromeElement.ORIENTATION_MARKERS)
        val showRecipeIndicators = chromeVisibility.isVisible(ChromeElement.RECIPE_INDICATORS)
        for (placedObject in frame.placedObjects) {
            if (placedObject.id in spriteDrawnIds) continue
            drawPlacedObjectOutline(ctx, frame, placedObject)
            if (showOrientationMarkers) drawOrientationMarker(ctx, placedObject)
            if (showRecipeIndicators) drawRecipeIndicators(ctx, placedObject)
        }
        for (product in frame.activeProducts) {
            if (product.id in spriteDrawnProductIds) continue
            drawProductOutline(ctx, frame, product)
        }
        if (chromeVisibility.isVisible(ChromeElement.HOVER_HIGHLIGHTS)) drawAssignmentTargetHover(ctx)
        if (chromeVisibility.isVisible(ChromeElement.FAILURE_BLINK)) drawFailureBlink(ctx, frame)
    }

    private fun drawRecipeIndicators(ctx: ShopFloorRenderContext, placedObject: PlacedShopObject) {
        val renderer = ctx.shapeRenderer
        if (placedObject !is PlacedShopObject.Machine) return
        val recipeState = shopFloor.machineRecipeStateFor(placedObject.id) ?: return
        if (recipeState.isEmpty) return

        val tile = placedObject.position
        val baseX = shopFloor.grid.worldXFor(tile)
        val baseY = shopFloor.grid.worldYFor(tile)

        val bufferTotal = recipeState.inputBuffer.values.sum()
        if (bufferTotal > 0) {
            renderer.color = ctx.colors { floor.recipeInput }
            for (i in 0 until bufferTotal.coerceAtMost(6)) {
                renderer.rect(baseX + 4f + (i * 4f), baseY + 4f, 3f, 3f)
            }
        }

        val queueSize = recipeState.outputQueue.size
        if (queueSize > 0) {
            renderer.color = ctx.colors { floor.recipeOutput }
            for (i in 0 until queueSize.coerceAtMost(6)) {
                renderer.rect(baseX + GameConfig.tileSize - 7f - (i * 4f), baseY + GameConfig.tileSize - 7f, 3f, 3f)
            }
        }
    }

    private fun drawAssignmentTargetHover(ctx: ShopFloorRenderContext) {
        val renderer = ctx.shapeRenderer
        if (!workerAssignment.hasPendingAssignment) return

        val hoveredId = hoverState.hoveredObjectId ?: return
        val machine = shopFloor.findObjectById(hoveredId) as? PlacedShopObject.Machine ?: return

        renderer.color = ctx.colors { floor.assignmentHover }
        for (tile in shopFloor.occupiedTilesFor(machine)) {
            renderer.rect(
                shopFloor.grid.worldXFor(tile) + 1f,
                shopFloor.grid.worldYFor(tile) + 1f,
                GameConfig.tileSize - 2f,
                GameConfig.tileSize - 2f
            )
        }
    }

    private fun drawPlacedObjectFill(
        ctx: ShopFloorRenderContext,
        frame: ShopFloorFrame,
        placedObject: PlacedShopObject
    ) {
        val renderer = ctx.shapeRenderer
        val lift = frame.liftOf(placedObject)
        if (placedObject is PlacedShopObject.Worker) {
            val renderPosition = frame.renderPositionOf(placedObject)
            renderer.color = ctx.colors.workerFill(placedObject.workerRole)
            renderer.circle(
                renderPosition.worldX + GameConfig.tileSize / 2f,
                renderPosition.worldY + GameConfig.tileSize / 2f + lift,
                12f
            )
            return
        }

        val machine = catalogLookup.machineSpecsById[placedObject.catalogId]
        renderer.color = ctx.colors.machineFill(machine)
        for (tile in shopFloor.occupiedTilesFor(placedObject)) {
            renderer.rect(
                shopFloor.grid.worldXFor(tile) + 4f,
                shopFloor.grid.worldYFor(tile) + 4f + lift,
                GameConfig.tileSize - 8f,
                GameConfig.tileSize - 8f
            )
        }
    }

    private fun drawPlacedObjectOutline(
        ctx: ShopFloorRenderContext,
        frame: ShopFloorFrame,
        placedObject: PlacedShopObject
    ) {
        val renderer = ctx.shapeRenderer
        val lift = frame.liftOf(placedObject)
        if (placedObject is PlacedShopObject.Worker) {
            val renderPosition = frame.renderPositionOf(placedObject)
            renderer.color = ctx.colors { workers.outline }
            renderer.circle(
                renderPosition.worldX + GameConfig.tileSize / 2f,
                renderPosition.worldY + GameConfig.tileSize / 2f + lift,
                14f
            )

            if (placedObject.id == workerAssignment.assignmentPendingWorkerId) {
                renderer.color = ctx.colors { accents.highlight }
                renderer.circle(
                    renderPosition.worldX + GameConfig.tileSize / 2f,
                    renderPosition.worldY + GameConfig.tileSize / 2f + lift,
                    18f
                )
            }
            return
        }

        renderer.color = ctx.colors.machineOutline(catalogLookup.machineSpecsById[placedObject.catalogId])
        for (tile in shopFloor.occupiedTilesFor(placedObject)) {
            renderer.rect(
                shopFloor.grid.worldXFor(tile) + 2f,
                shopFloor.grid.worldYFor(tile) + 2f + lift,
                GameConfig.tileSize - 4f,
                GameConfig.tileSize - 4f
            )
        }
    }

    private fun drawProductFill(ctx: ShopFloorRenderContext, frame: ShopFloorFrame, product: ShopProduct) {
        val renderer = ctx.shapeRenderer
        val renderPosition = frame.renderPositionOf(product) ?: return
        renderer.color = ctx.colors.productFill(product.faultReason)
        renderer.rect(
            renderPosition.worldX + 12f,
            renderPosition.worldY + 12f,
            GameConfig.tileSize - 24f,
            GameConfig.tileSize - 24f
        )
    }

    private fun drawProductOutline(ctx: ShopFloorRenderContext, frame: ShopFloorFrame, product: ShopProduct) {
        val renderer = ctx.shapeRenderer
        val renderPosition = frame.renderPositionOf(product) ?: return
        renderer.color = when (product.state) {
            ShopProductState.ON_BELT -> ctx.colors { products.outlineOnBelt }
            ShopProductState.ON_FLOOR -> ctx.colors { products.outlineOnFloor }
            ShopProductState.CARRIED -> ctx.colors { accents.highlight }
        }
        renderer.rect(
            renderPosition.worldX + 10f,
            renderPosition.worldY + 10f,
            GameConfig.tileSize - 20f,
            GameConfig.tileSize - 20f
        )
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

    private fun drawFailureBlink(ctx: ShopFloorRenderContext, frame: ShopFloorFrame) {
        val renderer = ctx.shapeRenderer
        if (!failureBlink.isVisibleFrame()) return

        renderer.color = ctx.colors { floor.failureBlink }
        when (val target = failureBlink.target) {
            null -> return
            is BlinkTarget.Tile -> drawBlinkFrame(
                renderer,
                shopFloor.grid.worldXFor(target.tile),
                shopFloor.grid.worldYFor(target.tile)
            )
            is BlinkTarget.PlacedUnit -> {
                val unit = shopFloor.findObjectById(target.objectId) ?: return
                // A walking worker is drawn between tiles, so its blink follows the drawn position.
                if (unit is PlacedShopObject.Worker) {
                    val position = frame.renderPositionOf(unit)
                    drawBlinkFrame(renderer, position.worldX, position.worldY)
                } else {
                    for (tile in shopFloor.occupiedTilesFor(unit)) {
                        drawBlinkFrame(renderer, shopFloor.grid.worldXFor(tile), shopFloor.grid.worldYFor(tile))
                    }
                }
            }
        }
    }

    private fun drawBlinkFrame(renderer: ShapeRenderer, x: Float, y: Float) {
        renderer.rect(x, y, GameConfig.tileSize, GameConfig.tileSize)
        renderer.rect(x + 3f, y + 3f, GameConfig.tileSize - 6f, GameConfig.tileSize - 6f)
    }
}
