package com.faultory.editor.ui.map

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.factorymap.BuildingStatus
import com.faultory.core.factorymap.unplacedAreas
import com.faultory.core.factorymap.wallOpenings
import com.faultory.core.scenery.SceneryColor
import com.faultory.core.scenery.SceneryContent
import com.faultory.core.scenery.SceneryLayout
import com.faultory.core.screens.factorymap.worldBounds
import com.faultory.core.shop.TileRect
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.theme.missingMapColor
import com.faultory.editor.ui.canvas.CanvasActor
import com.faultory.editor.ui.canvas.CanvasGround
import com.faultory.editor.ui.canvas.union
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.SelectionBus
import com.kotcrab.vis.ui.VisUI

/**
 * The factory map on a canvas: buildings, belts, routes with their stops, and props, as shapes.
 *
 * While [preview] is on, the game's scene moves on the map instead of the editing aids, and the
 * pointer only pans and zooms.
 */
class MapCanvasActor(
    session: EditorSession,
    private val controller: MapCanvasController,
    private val preview: MapPreviewRun,
    private val bus: SelectionBus = SelectionBus,
) : CanvasActor(session, controller) {
    private val tint = Color()
    private val actorBounds = Rectangle()

    override val isViewOnly: Boolean get() = preview.isOn

    override fun layOut(document: EditorDocument, content: SceneryContent): CanvasGround {
        val map = document.factoryMap
        val cells = map.camera.limit.union(map.grounds.expandedBy(1))
        return CanvasGround(SceneryLayout.build(map.scenery, map.grounds, map.wallOpenings(), content, cells), cells)
    }

    override fun act(delta: Float) {
        super.act(delta)
        preview.update(delta.coerceAtMost(MAX_PREVIEW_DELTA))
    }

    override fun drawContent(batch: Batch, document: EditorDocument) {
        val running = preview.current?.takeIf { it.document === document }
        drawBelts(document)
        running?.let(::drawCargo)
        drawStanding(document, running)
        if (running == null) {
            drawRoutes(document)
            drawFrames(document)
        } else {
            drawActors(batch, running)
            drawPropActions(batch, document, running)
        }
        drawNames(batch, document, running)
    }

    private fun drawBelts(document: EditorDocument) {
        document.factoryMap.belts.forEach { belt ->
            val selected = !preview.isOn && isSelected(MapElementKind.BELT, belt.id)
            drawPath(belt.checkpoints, BELT_INSET, if (selected) SELECTED else BELT)
            if (!preview.isOn) drawPoints(belt.checkpoints, selected, controller.selectedPoint)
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
            setFallback(running.document, actor.colorRgba)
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
            setFallback(document, SceneryColor.parseOrNull(prop.fallbackColor))
            val position = prop.position
            fill(position.x.toFloat(), position.y.toFloat(), prop.size.width, prop.size.height, tint)
            frameIfSelected(MapElementKind.PROP, prop.id, prop.area)
        }
        map.unplacedAreas(document.levelCatalog.levels.map { it.id }).values.forEach { area ->
            fill(area.x.toFloat(), area.y.toFloat(), area.width.toFloat(), area.height.toFloat(), UNPLACED)
        }
    }

    private fun setFallback(document: EditorDocument, rgba: Int?) {
        if (rgba == null) tint.set(document.uiTheme.missingMapColor()) else Color.rgba8888ToColor(tint, rgba)
    }

    private fun drawRoutes(document: EditorDocument) {
        document.factoryMap.routes.forEach { route ->
            val selected = bus.current == AssetSelection.MapElement(MapElementKind.ROUTE, route.id)
            drawPath(route.path, ROUTE_INSET, if (selected) SELECTED else ROUTE)
            drawPoints(route.path, selected, controller.selectedPoint)
            route.stops.mapNotNull { route.path.getOrNull(it.pathIndex) }.forEach { mark(it, STOP_INSET, STOP) }
        }
    }

    private fun drawFrames(document: EditorDocument) {
        val map = document.factoryMap
        MapArea.entries.forEach { area ->
            val held = controller.tool == MapTool.AREAS && controller.area == area
            drawFrame(area.of(map), frameColor(area), held)
        }
        controller.paintPreview?.let { drawFrame(it, SELECTED, true) }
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
        if (!preview.isOn && isSelected(kind, id)) drawFrame(area, SELECTED, true)
    }

    private fun isSelected(kind: MapElementKind, id: String) = bus.current == AssetSelection.MapElement(kind, id)

    private companion object {
        const val NAME_PAD = 3f
        const val WALL_SHARE = 0.4f
        const val BELT_INSET = 0.15f
        const val ROUTE_INSET = 0.38f
        const val STOP_INSET = 0.34f
        const val CARGO_SIZE = 0.4f
        const val MAX_PREVIEW_DELTA = 0.1f
        val CARGO = Color(0.95f, 0.8f, 0.35f, 1f)
        val BELT = Color(0.25f, 0.3f, 0.4f, 1f)
        val ROUTE = Color(0.35f, 0.75f, 0.95f, 0.85f)
        val STOP = Color(0.9f, 0.25f, 0.6f, 1f)
        val WALL = Color(0.45f, 0.35f, 0.3f, 1f)
        val ROOF = Color(0.65f, 0.4f, 0.3f, 1f)
        val UNPLACED = Color(0.55f, 0.55f, 0.6f, 0.9f)
    }
}
