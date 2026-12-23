package com.faultory.editor.ui.map

import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.ui.Widget
import com.badlogic.gdx.utils.Disposable
import com.faultory.core.config.GameConfig
import com.faultory.core.factorymap.BuildingStatus
import com.faultory.core.factorymap.unplacedAreas
import com.faultory.core.factorymap.wallOpenings
import com.faultory.core.scenery.SceneryColor
import com.faultory.core.scenery.SceneryLayout
import com.faultory.core.screens.factorymap.worldBounds
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.core.shop.tilesThrough
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.ui.HoverScrollFocus
import com.faultory.editor.ui.inspector.SceneryPainter
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.SelectionBus
import com.kotcrab.vis.ui.VisUI
import kotlin.math.abs
import kotlin.math.pow

/**
 * The factory map, drawn from the session's document as it stands: scenery and walls, buildings,
 * belts, routes with their stops, and props, as shapes. The pointer goes to [controller]; a right or
 * middle drag, or a drag the tool declines, pans, and the wheel zooms.
 *
 * While [preview] is on, the game's scene moves on the map instead of the editing aids, and the
 * pointer only pans and zooms.
 */
class MapCanvasActor(
    private val session: EditorSession,
    private val controller: MapCanvasController,
    private val preview: MapPreviewRun,
    private val bus: SelectionBus = SelectionBus,
) : Widget(), Disposable {
    private val painter = SceneryPainter(session.repository.rootPath)
    private val view = CanvasView()
    private var shown: Scene? = null
    private val tint = Color()
    private val actorBounds = Rectangle()

    private class Scene(val document: EditorDocument, val layout: SceneryLayout, val cells: TileRect)

    init {
        addListener(PointerListener())
    }

    private fun scene(): Scene {
        val document = session.document
        shown?.takeIf { it.document === document }?.let { return it }
        val map = document.factoryMap
        val cells = union(map.camera.limit, map.grounds.expandedBy(1))
        val layout = SceneryLayout.build(
            map.scenery,
            map.grounds,
            map.wallOpenings(),
            document.sceneryContent(),
            cells,
        )
        painter.forgetArt()
        return Scene(document, layout, cells).also { shown = it }
    }

    override fun act(delta: Float) {
        super.act(delta)
        preview.update(delta.coerceAtMost(MAX_PREVIEW_DELTA))
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        validate()
        val scene = scene()
        if (view.pixelsPerTile <= 0f) view.fit(scene.cells, width, height)
        if (view.pixelsPerTile <= 0f) return
        batch.flush()
        if (!clipBegin()) return
        val previous = batch.packedColor
        painter.frame(batch, view, x, y)
        painter.scenery(scene.layout, scene.document.sceneryContent(), scene.cells)
        val running = preview.current?.takeIf { it.document === scene.document }
        drawBelts(scene.document)
        running?.let(::drawCargo)
        drawStanding(scene.document, running)
        if (running == null) {
            drawRoutes(scene.document)
            drawFrames(scene.document)
        } else {
            drawActors(batch, running)
            drawPropActions(batch, scene.document, running)
        }
        drawNames(batch, scene.document, running)
        batch.packedColor = previous
        batch.flush()
        clipEnd()
    }

    private fun drawBelts(document: EditorDocument) {
        document.factoryMap.belts.forEach { belt ->
            val selected = !preview.isOn && isSelected(MapElementKind.BELT, belt.id)
            tilesThrough(belt.checkpoints).forEach { mark(it, BELT_INSET, if (selected) SELECTED else BELT) }
            if (!preview.isOn) drawPoints(belt.checkpoints, selected)
        }
    }

    private fun drawCargo(running: MapPreview) {
        running.scene.cargo.forEach { cargo ->
            fill(cargo.x - CARGO_SIZE / 2f, cargo.y - CARGO_SIZE / 2f, CARGO_SIZE, CARGO_SIZE, CARGO)
        }
    }

    /** Each actor as a block of its colour, with the action that a skin would play. */
    private fun drawActors(batch: Batch, running: MapPreview) {
        val actors = running.scene.actors
        actors.forEach { actor ->
            val bounds = actor.worldBounds(actorBounds)
            Color.rgba8888ToColor(tint, actor.colorRgba)
            val tile = GameConfig.tileSize
            fill(bounds.x / tile, bounds.y / tile, bounds.width / tile, bounds.height / tile, tint)
        }
        val font = VisUI.getSkin().getFont("default-font")
        font.color = Color.WHITE
        actors.forEach { actor ->
            val left = x + view.x(actor.x - actor.actor.size.width / 2f)
            font.draw(batch, actor.action, left, y + view.y(actor.y))
        }
    }

    private fun drawPropActions(batch: Batch, document: EditorDocument, running: MapPreview) {
        val font = VisUI.getSkin().getFont("default-font")
        font.color = Color.WHITE
        document.factoryMap.props.filter { running.scene.isPropVisible(it.id) }.forEach { prop ->
            val action = running.scene.propAction(prop.id) ?: return@forEach
            val position = prop.position
            font.draw(batch, action, x + view.x(position.x.toFloat()), y + view.y(position.y.toFloat()))
        }
    }

    /** A running preview hides what a stage hides and greys the locked buildings. */
    private fun drawStanding(document: EditorDocument, running: MapPreview?) {
        val map = document.factoryMap
        map.buildings.forEach { building ->
            val area = building.area
            val wall = area.height * WALL_SHARE
            fill(area.x.toFloat(), area.y.toFloat(), area.width.toFloat(), wall, WALL)
            val isLocked = running?.levels?.get(building.levelId)?.status == BuildingStatus.LOCKED
            val roof = if (isLocked) UNPLACED else ROOF
            fill(area.x.toFloat(), area.y + wall, area.width.toFloat(), area.height - wall, roof)
            frameIfSelected(MapElementKind.BUILDING, building.id, area)
        }
        map.props.filter { running?.scene?.isPropVisible(it.id) != false }.forEach { prop ->
            val rgba = SceneryColor.parseOrNull(prop.fallbackColor)
            if (rgba == null) tint.set(Color.MAGENTA) else Color.rgba8888ToColor(tint, rgba)
            val position = prop.position
            fill(position.x.toFloat(), position.y.toFloat(), prop.size.width, prop.size.height, tint)
            frameIfSelected(MapElementKind.PROP, prop.id, prop.area)
        }
        map.unplacedAreas(document.levelCatalog.levels.map { it.id }).values.forEach { area ->
            fill(area.x.toFloat(), area.y.toFloat(), area.width.toFloat(), area.height.toFloat(), UNPLACED)
        }
    }

    private fun drawRoutes(document: EditorDocument) {
        document.factoryMap.routes.forEach { route ->
            val selected = bus.current == AssetSelection.MapElement(MapElementKind.ROUTE, route.id)
            tilesThrough(route.path).forEach { mark(it, ROUTE_INSET, if (selected) SELECTED else ROUTE) }
            drawPoints(route.path, selected)
            route.stops.mapNotNull { route.path.getOrNull(it.pathIndex) }.forEach { mark(it, STOP_INSET, STOP) }
        }
    }

    private fun drawPoints(points: List<TileCoordinate>, selected: Boolean) {
        points.forEachIndexed { index, point ->
            val held = selected && controller.selectedPoint == index
            mark(point, POINT_INSET, if (held) HELD else if (selected) SELECTED else POINT)
        }
    }

    private fun drawFrames(document: EditorDocument) {
        val map = document.factoryMap
        MapArea.entries.forEach { area ->
            val held = controller.tool == MapTool.AREAS && controller.area == area
            painter.outline(area.of(map), if (held) SELECTED else frameColor(area), if (held) HELD_LINE else LINE)
        }
        controller.paintPreview?.let { painter.outline(it, SELECTED, HELD_LINE) }
    }

    private fun frameColor(area: MapArea): Color = when (area) {
        MapArea.GROUNDS -> Color.WHITE
        MapArea.CAMERA_REST -> Color.YELLOW
        MapArea.CAMERA_LIMIT -> Color.RED
    }

    /** Level names on buildings and stand-ins; a preview adds stars and what stages make them play. */
    private fun drawNames(batch: Batch, document: EditorDocument, running: MapPreview?) {
        val font = VisUI.getSkin().getFont("default-font")
        val map = document.factoryMap
        val names = map.buildings.map { it.levelId to it.area } +
            map.unplacedAreas(document.levelCatalog.levels.map { it.id }).toList()
        font.color = Color.WHITE
        names.forEach { (name, area) ->
            val left = x + view.x(area.x.toFloat()) + NAME_PAD
            val top = y + view.y((area.maxY + 1).toFloat()) - NAME_PAD
            font.draw(batch, running?.let { labelOf(it, name) } ?: name, left, top)
        }
    }

    private fun labelOf(running: MapPreview, levelId: String): String {
        val status = running.levels[levelId]
        val notes = listOfNotNull(
            status?.let { "${it.stars} stars" },
            "locked".takeIf { status?.status == BuildingStatus.LOCKED },
            running.scene.buildingAction(levelId),
        )
        return "$levelId (${notes.joinToString()})"
    }

    private fun frameIfSelected(kind: MapElementKind, id: String, area: TileRect) {
        if (!preview.isOn && isSelected(kind, id)) painter.outline(area, SELECTED, HELD_LINE)
    }

    private fun isSelected(kind: MapElementKind, id: String) = bus.current == AssetSelection.MapElement(kind, id)

    private fun mark(tile: TileCoordinate, inset: Float, color: Color) {
        fill(tile.x + inset, tile.y + inset, 1f - 2 * inset, 1f - 2 * inset, color)
    }

    private fun fill(tileX: Float, tileY: Float, width: Float, height: Float, color: Color) {
        painter.fill(tileX, tileY, width, height, color)
    }

    private fun union(a: TileRect, b: TileRect): TileRect = spanning(
        TileCoordinate(minOf(a.x, b.x), minOf(a.y, b.y)),
        TileCoordinate(maxOf(a.maxX, b.maxX), maxOf(a.maxY, b.maxY)),
    )

    override fun dispose() {
        painter.dispose()
    }

    private inner class PointerListener : InputListener() {
        private var button = NO_BUTTON
        private var isPanning = false
        private var lastX = 0f
        private var lastY = 0f
        private var travelled = 0f

        override fun touchDown(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int): Boolean {
            if (this.button != NO_BUTTON || view.pixelsPerTile <= 0f) return false
            this.button = button
            lastX = x
            lastY = y
            travelled = 0f
            stage?.keyboardFocus = this@MapCanvasActor
            isPanning = button != Input.Buttons.LEFT || preview.isOn || !controller.press(view.tileAt(x, y))
            return true
        }

        override fun touchDragged(event: InputEvent, x: Float, y: Float, pointer: Int) {
            travelled += abs(x - lastX) + abs(y - lastY)
            if (isPanning) view.panBy(x - lastX, y - lastY) else controller.drag(view.tileAt(x, y))
            lastX = x
            lastY = y
        }

        override fun touchUp(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int) {
            if (this.button == NO_BUTTON) return
            if (this.button == Input.Buttons.LEFT) {
                controller.release()
            } else if (this.button == Input.Buttons.RIGHT && travelled < CLICK_SLOP && !preview.isOn) {
                controller.secondaryClick(view.tileAt(x, y))
            }
            this.button = NO_BUTTON
        }

        override fun scrolled(event: InputEvent, x: Float, y: Float, amountX: Float, amountY: Float): Boolean {
            view.zoomAt(x, y, ZOOM_STEP.pow(-amountY))
            return true
        }

        override fun enter(event: InputEvent, x: Float, y: Float, pointer: Int, fromActor: Actor?) {
            if (pointer == HoverScrollFocus.MOUSE) stage?.scrollFocus = this@MapCanvasActor
        }

        override fun exit(event: InputEvent, x: Float, y: Float, pointer: Int, toActor: Actor?) {
            if (pointer != HoverScrollFocus.MOUSE) return
            val stage = stage ?: return
            stage.scrollFocus = HoverScrollFocus.releaseOnExit(stage.scrollFocus, this@MapCanvasActor)
        }

        override fun keyDown(event: InputEvent, keycode: Int): Boolean {
            if (preview.isOn || keycode != Input.Keys.FORWARD_DEL && keycode != Input.Keys.BACKSPACE) return false
            controller.delete()
            return true
        }
    }

    private companion object {
        const val NO_BUTTON = -1
        const val CLICK_SLOP = 4f
        const val ZOOM_STEP = 1.15f
        const val LINE = 1f
        const val HELD_LINE = 3f
        const val NAME_PAD = 3f
        const val WALL_SHARE = 0.4f
        const val BELT_INSET = 0.15f
        const val ROUTE_INSET = 0.38f
        const val POINT_INSET = 0.22f
        const val STOP_INSET = 0.34f
        const val CARGO_SIZE = 0.4f
        const val MAX_PREVIEW_DELTA = 0.1f
        val CARGO = Color(0.95f, 0.8f, 0.35f, 1f)
        val BELT = Color(0.25f, 0.3f, 0.4f, 1f)
        val ROUTE = Color(0.35f, 0.75f, 0.95f, 0.85f)
        val POINT = Color(0.8f, 0.85f, 0.9f, 1f)
        val SELECTED = Color(1f, 0.85f, 0.2f, 1f)
        val HELD = Color(1f, 0.45f, 0.1f, 1f)
        val STOP = Color(0.9f, 0.25f, 0.6f, 1f)
        val WALL = Color(0.45f, 0.35f, 0.3f, 1f)
        val ROOF = Color(0.65f, 0.4f, 0.3f, 1f)
        val UNPLACED = Color(0.55f, 0.55f, 0.6f, 0.9f)
    }
}
