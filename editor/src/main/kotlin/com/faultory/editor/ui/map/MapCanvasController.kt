package com.faultory.editor.ui.map

import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapSize
import com.faultory.core.shop.ScenerySpec
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.editor.model.BeltCollection
import com.faultory.editor.model.BuildingCollection
import com.faultory.editor.model.LevelCollection
import com.faultory.editor.model.CatalogCollection
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.model.PropCollection
import com.faultory.editor.model.RouteCollection
import com.faultory.editor.ui.canvas.CanvasController
import com.faultory.editor.ui.canvas.Drag
import com.faultory.editor.ui.canvas.EditablePath
import com.faultory.editor.ui.canvas.PathEditing
import com.faultory.editor.ui.canvas.PointPath
import com.faultory.editor.ui.canvas.RectGrab
import com.faultory.editor.ui.canvas.dragRect
import com.faultory.editor.ui.canvas.freeId
import com.faultory.editor.ui.canvas.movedBy
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.SelectionBus

enum class MapTool(val label: String) {
    SELECT("Select and move"),
    RESIZE("Resize"),
    DRAW_PATH("Draw path"),
    PLACE_PROP("Place prop"),
    PAINT_TERRAIN("Paint terrain"),
    AREAS("Grounds and camera"),
}

/** The rects the [MapTool.AREAS] tool edits, one at a time because they may coincide. */
enum class MapArea(val label: String) {
    GROUNDS("Grounds"),
    CAMERA_REST("Camera rest"),
    CAMERA_LIMIT("Camera limit");

    fun of(map: FactoryMap): TileRect = when (this) {
        GROUNDS -> map.grounds
        CAMERA_REST -> map.camera.rest
        CAMERA_LIMIT -> map.camera.limit
    }

    fun store(map: FactoryMap, rect: TileRect): FactoryMap = when (this) {
        GROUNDS -> map.copy(grounds = rect)
        CAMERA_REST -> map.copy(camera = map.camera.copy(rest = rect))
        CAMERA_LIMIT -> map.copy(camera = map.camera.copy(limit = rect))
    }
}

/** What the tools of the map canvas do to the factory map. */
class MapCanvasController(
    session: EditorSession,
    bus: SelectionBus = SelectionBus,
) : CanvasController(session, bus) {
    var tool = MapTool.SELECT
        set(value) {
            field = value
            message = null
        }

    var area = MapArea.GROUNDS

    private val paths = PathEditing(::pathOf, ::storePath)

    /** The point of the selected path that Delete removes. */
    val selectedPoint: Int?
        get() = paths.heldIn(bus.current as? AssetSelection.MapElement)

    override val scenery: ScenerySpec get() = document.factoryMap.scenery

    override fun storeScenery(scenery: ScenerySpec) = editMap { it.copy(scenery = scenery) }

    override fun selectSceneryOwner() = bus.select(AssetSelection.MapRoot)

    override fun startDrag(tile: TileCoordinate): Drag? = when (tool) {
        MapTool.SELECT -> pressSelect(tile)
        MapTool.RESIZE -> pressResize(tile)
        MapTool.DRAW_PATH -> pressDraw(tile)
        MapTool.PLACE_PROP -> pressPlace(tile)
        MapTool.PAINT_TERRAIN -> paintTerrain(tile)
        MapTool.AREAS -> pressArea(tile)
    }

    /** Removes the path point, or in the paint tool the topmost terrain region, at [tile]. */
    override fun removeAt(tile: TileCoordinate) {
        if (tool == MapTool.PAINT_TERRAIN) {
            eraseTerrain(tile)
            return
        }
        val hit = pick(document, bus.current, tile) as? MapHit.Point ?: return
        bus.select(hit.selection)
        message = paths.remove(hit.selection, hit.index)
    }

    /** Removes the selected path point, or else the selected element. */
    override fun removeSelected() {
        val selection = bus.current as? AssetSelection.MapElement ?: return
        val index = selectedPoint
        if (index != null) {
            message = paths.remove(selection, index)
            return
        }
        session.delete(selection)
        bus.select(AssetSelection.MapRoot)
    }

    private fun pressSelect(tile: TileCoordinate): Drag? {
        paths.letGo()
        return when (val hit = pick(document, bus.current, tile)) {
            null -> {
                bus.select(AssetSelection.MapRoot)
                null
            }
            is MapHit.Point -> dragPoint(hit.selection, hit.index)
            is MapHit.Line -> dragLine(hit.selection, tile)
            is MapHit.Building -> dragBuilding(hit, tile)
            is MapHit.Prop -> dragProp(hit, tile)
            is MapHit.Unplaced -> dragUnplaced(hit, tile)
        }
    }

    private fun pressResize(tile: TileCoordinate): Drag? {
        val hit = pick(document, bus.current, tile)
        val (selection, rect) = when (hit) {
            is MapHit.Building -> hit.selection to hit.area
            is MapHit.Prop -> hit.selection to hit.area
            else -> return null
        }
        bus.select(selection)
        val grab = RectGrab.of(rect, tile)
        if (grab.isInside) message = "Drag an edge or a corner to resize."
        return Drag({ to -> if (!grab.isInside) resize(selection, grab.resize(rect, to)) })
    }

    private fun resize(selection: AssetSelection.MapElement, rect: TileRect) {
        if (selection.kind == MapElementKind.BUILDING) {
            val building = BuildingCollection.find(document, selection.id) ?: return
            store(BuildingCollection, selection.id, building.copy(area = rect))
        } else {
            val prop = PropCollection.find(document, selection.id) ?: return
            val resized = prop.copy(
                position = TileCoordinate(rect.x, rect.y),
                size = MapSize(rect.width.toFloat(), rect.height.toFloat()),
            )
            store(PropCollection, selection.id, resized)
        }
    }

    private fun pressDraw(tile: TileCoordinate): Drag {
        val hit = pick(document, bus.current, tile)
        if (hit is MapHit.Point) return dragPoint(hit.selection, hit.index)
        val selected = (bus.current as? AssetSelection.MapElement)?.takeIf { pathOf(it) != null }
        if (selected != null) return paths.insert(selected, tile).also { bus.select(selected) }
        return if (hit is MapHit.Line) dragLine(hit.selection, tile) else drawRoute(tile)
    }

    private fun drawRoute(tile: TileCoordinate): Drag =
        paths.start(create(RouteCollection, freeId(RouteCollection.ids(document), "route")), tile)

    private fun pressPlace(tile: TileCoordinate): Drag {
        val hit = pick(document, bus.current, tile)
        if (hit is MapHit.Prop) return dragProp(hit, tile)
        val selection = create(PropCollection, freeId(PropCollection.ids(document), "prop"))
        val prop = checkNotNull(PropCollection.find(document, selection.id))
        store(PropCollection, selection.id, prop.copy(position = tile))
        return Drag({ to -> store(PropCollection, selection.id, prop.copy(position = to)) })
    }

    private fun pressArea(tile: TileCoordinate): Drag? {
        bus.select(AssetSelection.MapRoot)
        val edited = area
        return dragRect(edited.of(document.factoryMap), tile) { next -> editMap { edited.store(it, next) } }
    }

    private fun dragPoint(selection: AssetSelection.MapElement, index: Int): Drag {
        bus.select(selection)
        return paths.dragPoint(selection, index)
    }

    private fun dragLine(selection: AssetSelection.MapElement, from: TileCoordinate): Drag {
        bus.select(selection)
        return paths.dragLine(selection, from)
    }

    private fun dragBuilding(hit: MapHit.Building, from: TileCoordinate): Drag {
        bus.select(hit.selection)
        val building = checkNotNull(BuildingCollection.find(document, hit.selection.id))
        return Drag({ to ->
            store(BuildingCollection, building.id, building.copy(area = hit.area.movedBy(from, to)))
        })
    }

    private fun dragProp(hit: MapHit.Prop, from: TileCoordinate): Drag {
        bus.select(hit.selection)
        val prop = checkNotNull(PropCollection.find(document, hit.selection.id))
        return Drag({ to ->
            val position = TileCoordinate(prop.position.x + to.x - from.x, prop.position.y + to.y - from.y)
            store(PropCollection, prop.id, prop.copy(position = position))
        })
    }

    /** The building is created by the first move, so a click alone changes nothing. */
    private fun dragUnplaced(hit: MapHit.Unplaced, from: TileCoordinate): Drag {
        bus.select(AssetSelection.MapRoot)
        message = "Level '${hit.levelId}' has no building. Drag it to place one."
        var created: String? = null
        return Drag({ to ->
            val moved = hit.area.movedBy(from, to)
            if (created != null || moved != hit.area) {
                val id = created ?: freeId(BuildingCollection.ids(document), LevelCollection.buildingIdOf(hit.levelId))
                val building = LevelCollection.building(id, hit.levelId, moved)
                if (created == null) {
                    // Added where the drag puts it, so full grounds do not stop the author.
                    announcing { session.add(BuildingCollection, building) }
                    bus.select(BuildingCollection.selectionOf(id))
                    created = id
                    message = null
                } else {
                    // Undo or Delete can remove the building while the button is held.
                    store(BuildingCollection, id, building)
                }
            }
        })
    }

    private fun pathOf(selection: AssetSelection.MapElement): EditablePath? = when (selection.kind) {
        MapElementKind.BELT -> BeltCollection.find(document, selection.id)?.let { PointPath(it.checkpoints) }
        MapElementKind.ROUTE -> RouteCollection.find(document, selection.id)?.let {
            RoutePath(it.path, it.stops, it.loopFromIndex)
        }
        else -> null
    }

    private fun storePath(selection: AssetSelection.MapElement, path: EditablePath) {
        if (path is RoutePath) {
            val route = RouteCollection.find(document, selection.id) ?: return
            val updated = route.copy(path = path.points, stops = path.stops, loopFromIndex = path.loopFromIndex)
            store(RouteCollection, selection.id, updated)
        } else {
            val belt = BeltCollection.find(document, selection.id) ?: return
            store(BeltCollection, selection.id, belt.copy(checkpoints = path.points))
        }
    }

    private fun <T : Any> store(collection: CatalogCollection<T>, id: String, updated: T) =
        announcing { session.update(collection, id, updated) }

    private fun editMap(change: (FactoryMap) -> FactoryMap) =
        announcing { session.edit { it.copy(factoryMap = change(it.factoryMap)) } }

    private fun create(collection: CatalogCollection<*>, id: String): AssetSelection.MapElement {
        session.create(collection, id)
        val selection = collection.selectionOf(id) as AssetSelection.MapElement
        bus.select(selection)
        return selection
    }
}
