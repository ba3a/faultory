package com.faultory.editor.ui.inspector

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.ui.Widget
import com.badlogic.gdx.utils.Disposable
import com.faultory.core.scenery.SceneryContent
import com.faultory.core.scenery.SceneryLayout
import com.faultory.core.scenery.WallRing
import com.faultory.core.screens.shopfloor.SHOP_PLAY_WINDOW
import com.faultory.core.screens.worldview.CameraBounds
import com.faultory.core.screens.worldview.CameraTuning
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopGrid
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.editor.ui.canvas.SceneryPainter
import java.nio.file.Path

/**
 * A read-only picture of a blueprint's scenery, laid out by the very [SceneryLayout] the game uses
 * over the stretch the camera can ever show: terrain colours, then whatever tile and wall art has
 * been baked, then outlines of the floor (white), the camera's rest (yellow) and limit (red), the
 * belts (blue), belt openings in the wall (cyan) and pins (magenta). Call [show] after every edit.
 */
class SceneryPreviewActor(assetsRoot: Path) : Widget(), Disposable {
    private val painter = SceneryPainter(assetsRoot)
    private var model: Model? = null

    private class Model(
        val blueprint: ShopBlueprint,
        val content: SceneryContent,
        val layout: SceneryLayout,
        val area: TileRect,
        val beltPaths: List<List<TileCoordinate>>,
        val openings: Set<TileCoordinate>
    )

    /** Lays the scenery out afresh from [blueprint] and [content]. */
    fun show(blueprint: ShopBlueprint, content: SceneryContent) {
        val grid = ShopGrid(blueprint)
        val extent = CameraBounds.of(blueprint.camera, SHOP_PLAY_WINDOW).sceneryExtent(CameraTuning.ZOOM_LADDER)
        val openings = WallRing.openingsThrough(grid.floor, grid.orderedBeltPaths)
        val layout = SceneryLayout.build(blueprint.scenery, grid.floor, openings, content, extent)
        model = Model(blueprint, content, layout, extent, grid.orderedBeltPaths, openings)
        painter.forgetArt()
        invalidateHierarchy()
    }

    override fun getPrefWidth(): Float = PREVIEW_WIDTH

    override fun getPrefHeight(): Float =
        model?.let { SceneryPreviewFit.heightFor(it.area, PREVIEW_WIDTH) } ?: 0f

    override fun draw(batch: Batch, parentAlpha: Float) {
        val model = model ?: return
        val fit = SceneryPreviewFit(model.area, width, height)
        if (fit.pixelsPerTile <= 0f) return
        val previous = batch.packedColor
        painter.frame(batch, fit, x, y)
        painter.scenery(model.layout, model.content, model.area)
        drawOverlays(model)
        batch.packedColor = previous
    }

    private fun drawOverlays(model: Model) {
        val blueprint = model.blueprint
        painter.outline(blueprint.camera.limit, LIMIT_COLOR)
        painter.outline(blueprint.camera.rest, REST_COLOR)
        painter.outline(blueprint.floor, FLOOR_COLOR)
        model.beltPaths.flatten().forEach { tile ->
            painter.fill(tile.x + BELT_INSET, tile.y + BELT_INSET, BELT_SIZE, BELT_SIZE, BELT_COLOR)
        }
        model.openings.forEach { tile ->
            painter.outline(TileRect(tile.x, tile.y, 1, 1), OPENING_COLOR)
        }
        // A tile pin sits on a vertex, a wall pin in the middle of its cell.
        blueprint.scenery.tilePins.forEach { pin -> pinMarker(pin.x.toFloat(), pin.y.toFloat()) }
        blueprint.scenery.wallPins.forEach { pin -> pinMarker(pin.x + HALF_TILE, pin.y + HALF_TILE) }
    }

    private fun pinMarker(tileX: Float, tileY: Float) {
        val size = PIN_HALF * 2
        painter.fill(tileX - PIN_HALF, tileY - PIN_HALF, size, size, PIN_COLOR)
    }

    override fun dispose() {
        painter.dispose()
    }

    private companion object {
        const val PREVIEW_WIDTH = 640f
        const val HALF_TILE = 0.5f
        const val BELT_INSET = 0.3f
        const val BELT_SIZE = 0.4f
        const val PIN_HALF = 0.2f
        val FLOOR_COLOR = Color(1f, 1f, 1f, 0.9f)
        val REST_COLOR = Color(1f, 0.85f, 0.2f, 0.9f)
        val LIMIT_COLOR = Color(1f, 0.3f, 0.25f, 0.9f)
        val BELT_COLOR = Color(0.35f, 0.6f, 1f, 0.9f)
        val OPENING_COLOR = Color(0.2f, 1f, 1f, 1f)
        val PIN_COLOR = Color(1f, 0.2f, 1f, 1f)
    }
}
