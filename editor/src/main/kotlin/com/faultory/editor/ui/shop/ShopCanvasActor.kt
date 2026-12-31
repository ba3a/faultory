package com.faultory.editor.ui.shop

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.faultory.core.scenery.SceneryContent
import com.faultory.core.scenery.WallRing
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopGrid
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.core.shop.plus
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.EditorSession
import com.faultory.editor.ui.canvas.CanvasActor
import com.faultory.editor.ui.canvas.CanvasGround

/**
 * The selected blueprint on a canvas: its ground and walls as the game shows them, the belts with
 * their direction, the openings they make in the wall, the doors, the pins, and the floor and camera areas.
 */
class ShopCanvasActor(
    session: EditorSession,
    private val controller: ShopCanvasController,
) : CanvasActor(session, controller) {
    override val subject: Any? get() = controller.shopAssetPath

    override fun layOut(document: EditorDocument, content: SceneryContent): CanvasGround? =
        controller.shopAssetPath?.let { document.blueprints[it] }?.let { shopGround(it, content) }

    override fun drawContent(batch: Batch, document: EditorDocument) {
        val blueprint = controller.shopAssetPath?.let { document.blueprints[it] } ?: return
        drawBelts(blueprint)
        drawOpenings(blueprint)
        drawDoors(blueprint)
        drawPins(blueprint)
        drawFrames(blueprint)
    }

    private fun drawBelts(blueprint: ShopBlueprint) {
        val paths = ShopGrid(blueprint).orderedBeltPaths
        blueprint.conveyorBelts.zip(paths).forEach { (belt, path) ->
            val selected = controller.selectedBelt == belt.id
            drawPath(belt.checkpoints, BELT_INSET, if (selected) SELECTED else BELT)
            drawPoints(belt.checkpoints, selected, controller.selectedPoint)
            drawDirection(path)
        }
    }

    /** An arrow head on every tile of [path], pointing to where the belt carries. */
    private fun drawDirection(path: List<TileCoordinate>) {
        path.forEachIndexed { index, tile ->
            val from = path.getOrNull(index - 1) ?: tile
            val to = path.getOrNull(index + 1) ?: tile
            val ahead = if (to != tile) to else TileCoordinate(2 * tile.x - from.x, 2 * tile.y - from.y)
            val dx = (ahead.x - tile.x).toFloat()
            val dy = (ahead.y - tile.y).toFloat()
            if (dx == 0f && dy == 0f) return@forEachIndexed
            val x = tile.x + HALF_TILE
            val y = tile.y + HALF_TILE
            dot(x + dx * ARROW, y + dy * ARROW, ARROW_DOT, DIRECTION)
            dot(x - dy * ARROW, y + dx * ARROW, ARROW_DOT, DIRECTION)
            dot(x + dy * ARROW, y - dx * ARROW, ARROW_DOT, DIRECTION)
        }
    }

    private fun drawOpenings(blueprint: ShopBlueprint) {
        val grid = ShopGrid(blueprint)
        WallRing.openingsThrough(grid.floor, grid.orderedBeltPaths).forEach { tile ->
            drawFrame(TileRect(tile.x, tile.y, 1, 1), OPENING, false)
        }
    }

    /** The leaf in the wall, and a mark on the tile that visitors step on. */
    private fun drawDoors(blueprint: ShopBlueprint) {
        blueprint.doors.forEach { door ->
            mark(door.tile + door.side.step(), DOOR_INSET, DOOR)
            mark(door.tile, DOOR_TILE_INSET, DOOR)
        }
    }

    /** A tile pin sits on a vertex, a wall pin in the middle of its cell. */
    private fun drawPins(blueprint: ShopBlueprint) {
        blueprint.scenery.tilePins.forEach { pin -> dot(pin.x.toFloat(), pin.y.toFloat(), PIN, TILE_PIN) }
        blueprint.scenery.wallPins.forEach { pin -> dot(pin.x + HALF_TILE, pin.y + HALF_TILE, PIN, WALL_PIN) }
    }

    private fun drawFrames(blueprint: ShopBlueprint) {
        ShopArea.entries.forEach { area ->
            val held = controller.tool == ShopTool.AREAS && controller.area == area
            drawFrame(area.of(blueprint), frameColor(area), held)
        }
        controller.paintPreview?.let { drawFrame(it, SELECTED, true) }
    }

    private fun frameColor(area: ShopArea): Color = when (area) {
        ShopArea.FLOOR -> Color.WHITE
        ShopArea.CAMERA_REST -> Color.YELLOW
        ShopArea.CAMERA_LIMIT -> Color.RED
    }

    /** A square of [size] tiles centred on the point ([x], [y]). */
    private fun dot(x: Float, y: Float, size: Float, color: Color) {
        fill(x - size / 2f, y - size / 2f, size, size, color)
    }

    private companion object {
        const val HALF_TILE = 0.5f
        const val BELT_INSET = 0.15f
        const val ARROW = 0.2f
        const val ARROW_DOT = 0.14f
        const val DOOR_INSET = 0.1f
        const val DOOR_TILE_INSET = 0.3f
        const val PIN = 0.4f
        val BELT = Color(0.25f, 0.3f, 0.4f, 1f)
        val DIRECTION = Color(0.35f, 0.75f, 0.95f, 1f)
        val OPENING = Color(0.2f, 1f, 1f, 1f)
        val DOOR = Color(0.95f, 0.6f, 0.2f, 1f)
        val TILE_PIN = Color(1f, 0.2f, 1f, 1f)
        val WALL_PIN = Color(0.9f, 0.25f, 0.6f, 1f)
    }
}
