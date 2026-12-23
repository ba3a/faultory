package com.faultory.editor.ui.map

import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapSize
import com.faultory.core.shop.TerrainRegion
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

/**
 * What the canvas tools do to the document, in tiles. A press to its release is one history step,
 * and every change selects again, which is what makes the inspector redraw.
 */
class MapCanvasController(
    private val session: EditorSession,
    private val bus: SelectionBus = SelectionBus,
) {
    var tool = MapTool.SELECT
        set(value) {
            field = value
            message = null
        }

    /** The terrain the paint tool lays. */
    var terrain: String? = null

    var area = MapArea.GROUNDS

    /** Why the last action did nothing; null when it did something. */
    var message: String? = null
        private set

    /** The rect being painted, shown until the release stores it. */
    var paintPreview: TileRect? = null
        private set

    private var point: Pair<AssetSelection, Int>? = null
    private var drag: Drag? = null
    private val document get() = session.document

    private class Drag(val move: (TileCoordinate) -> Unit, val end: () -> Unit = {})

    /** The point of the selected path that Delete removes. */
    val selectedPoint: Int?
        get() = point?.takeIf { (owner, index) ->
            owner == bus.current && index <= (document.mapPaths()[owner]?.lastIndex ?: -1)
        }?.second

    /** The terrain ids the paint tool offers; [terrain] moves to the first one when its own is gone. */
    fun terrainChoices(): List<String> {
        val ids = document.terrainCatalog.terrains.map { it.id }
        terrain = terrain?.takeIf { it in ids } ?: ids.firstOrNull()
        return ids
    }

    /** Takes hold of whatever the tool acts on at [tile]; false leaves the press to the view. */
    fun press(tile: TileCoordinate): Boolean {
        if (isHeldByForm()) return false
        message = null
        session.history.beginGesture()
        drag = when (tool) {
            MapTool.SELECT -> pressSelect(tile)
            MapTool.RESIZE -> pressResize(tile)
            MapTool.DRAW_PATH -> pressDraw(tile)
            MapTool.PLACE_PROP -> pressPlace(tile)
            MapTool.PAINT_TERRAIN -> pressPaint(tile)
            MapTool.AREAS -> pressArea(tile)
        }
        return drag != null
    }

    fun drag(tile: TileCoordinate) {
        drag?.move?.invoke(tile)
    }

    fun release() {
        drag?.end?.invoke()
        drag = null
        session.history.endGesture()
    }

    /** Removes the path point, or in the paint tool the topmost terrain region, at [tile]. */
    fun secondaryClick(tile: TileCoordinate) {
        if (isHeldByForm()) return
        message = null
        session.history.endEdit()
        if (tool == MapTool.PAINT_TERRAIN) {
            removeRegion(tile)
            return
        }
        val hit = pick(document, bus.current, tile) as? MapHit.Point ?: return
        bus.select(hit.selection)
        removePoint(hit.selection, hit.index)
    }

    /** Removes the selected path point, or else the selected element. */
    fun delete() {
        if (isHeldByForm()) return
        message = null
        session.history.endEdit()
        val selection = bus.current as? AssetSelection.MapElement ?: return
        val index = selectedPoint
        if (index != null) {
            removePoint(selection, index)
            return
        }
        session.delete(selection)
        bus.select(AssetSelection.MapRoot)
    }

    /**
     * A canvas action re-renders the form. With an invalid value in it, the action only asks; the
     * author repeats it after giving the value up.
     */
    private fun isHeldByForm(): Boolean {
        if (!bus.isHeld) return false
        bus.leave {}
        return true
    }

    private fun pressSelect(tile: TileCoordinate): Drag? {
        point = null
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
        val selected = bus.current as? AssetSelection.MapElement
        val path = selected?.let(::pathOf)
        if (selected == null || path == null) {
            return if (hit is MapHit.Line) dragLine(hit.selection, tile) else drawRoute(tile)
        }
        val index = path.insertionIndex(tile) ?: path.points.size
        storePath(selected, path.inserted(index, tile))
        return dragPoint(selected, index)
    }

    /** A new route starting at [tile]; dragging on gives it its second point at once. */
    private fun drawRoute(tile: TileCoordinate): Drag {
        val selection = create(RouteCollection, freeId(RouteCollection, "route"))
        pathOf(selection)?.let { storePath(selection, it.copy(points = listOf(tile))) }
        point = selection to 0
        return Drag({ to ->
            val path = pathOf(selection)
            if (path != null && (path.points.size > 1 || to != tile)) {
                storePath(selection, path.copy(points = listOf(tile, to)))
                point = selection to 1
            }
        })
    }

    private fun pressPlace(tile: TileCoordinate): Drag {
        val hit = pick(document, bus.current, tile)
        if (hit is MapHit.Prop) return dragProp(hit, tile)
        val selection = create(PropCollection, freeId(PropCollection, "prop"))
        val prop = checkNotNull(PropCollection.find(document, selection.id))
        store(PropCollection, selection.id, prop.copy(position = tile))
        return Drag({ to -> store(PropCollection, selection.id, prop.copy(position = to)) })
    }

    private fun pressPaint(tile: TileCoordinate): Drag? {
        bus.select(AssetSelection.MapRoot)
        terrainChoices()
        val painted = terrain
        if (painted == null) {
            message = "Add a terrain first."
            return null
        }
        paintPreview = TileRect(tile.x, tile.y, 1, 1)
        return Drag(
            move = { to -> paintPreview = spanning(tile, to) },
            end = {
                paintPreview?.let { rect ->
                    editMap { map ->
                        val regions = map.scenery.regions + TerrainRegion(rect, painted)
                        map.copy(scenery = map.scenery.copy(regions = regions))
                    }
                }
                paintPreview = null
            },
        )
    }

    private fun removeRegion(tile: TileCoordinate) {
        val regions = document.factoryMap.scenery.regions
        val index = regions.indexOfLast { tile in it.area }
        if (index < 0) return
        bus.select(AssetSelection.MapRoot)
        editMap { map ->
            map.copy(scenery = map.scenery.copy(regions = regions.filterIndexed { at, _ -> at != index }))
        }
    }

    private fun pressArea(tile: TileCoordinate): Drag? {
        bus.select(AssetSelection.MapRoot)
        val edited = area
        val rect = edited.of(document.factoryMap)
        if (tile !in rect) return null
        val grab = RectGrab.of(rect, tile)
        return Drag({ to ->
            val next = if (grab.isInside) rect.movedBy(tile, to) else grab.resize(rect, to)
            editMap { edited.store(it, next) }
        })
    }

    private fun dragPoint(selection: AssetSelection.MapElement, index: Int): Drag {
        bus.select(selection)
        point = selection to index
        return Drag({ to -> pathOf(selection)?.let { storePath(selection, it.moved(index, to)) } })
    }

    private fun dragLine(selection: AssetSelection.MapElement, from: TileCoordinate): Drag {
        bus.select(selection)
        point = null
        val path = checkNotNull(pathOf(selection))
        return Drag({ to -> storePath(selection, path.translated(to.x - from.x, to.y - from.y)) })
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
                val id = created ?: freeId(BuildingCollection, LevelCollection.buildingIdOf(hit.levelId))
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

    private fun removePoint(selection: AssetSelection.MapElement, index: Int) {
        val path = pathOf(selection) ?: return
        when (val removal = path.removed(index)) {
            is PointRemoval.Refused -> message = removal.reason
            is PointRemoval.Removed -> {
                point = null
                storePath(selection, removal.path)
            }
        }
    }

    private fun pathOf(selection: AssetSelection.MapElement): EditablePath? = when (selection.kind) {
        MapElementKind.BELT -> BeltCollection.find(document, selection.id)?.let { EditablePath(it.checkpoints) }
        MapElementKind.ROUTE -> RouteCollection.find(document, selection.id)?.let {
            EditablePath(it.path, it.stops, it.loopFromIndex)
        }
        else -> null
    }

    private fun storePath(selection: AssetSelection.MapElement, path: EditablePath) {
        if (selection.kind == MapElementKind.BELT) {
            val belt = BeltCollection.find(document, selection.id) ?: return
            store(BeltCollection, selection.id, belt.copy(checkpoints = path.points))
        } else {
            val route = RouteCollection.find(document, selection.id) ?: return
            val updated = route.copy(path = path.points, stops = path.stops, loopFromIndex = path.loopFromIndex)
            store(RouteCollection, selection.id, updated)
        }
    }

    private fun <T : Any> store(collection: CatalogCollection<T>, id: String, updated: T) =
        announcing { session.update(collection, id, updated) }

    private fun editMap(change: (FactoryMap) -> FactoryMap) =
        announcing { session.edit { it.copy(factoryMap = change(it.factoryMap)) } }

    private fun announcing(change: () -> Unit) {
        val before = document
        change()
        if (document !== before) bus.select(bus.current)
    }

    private fun create(collection: CatalogCollection<*>, id: String): AssetSelection.MapElement {
        session.create(collection, id)
        val selection = collection.selectionOf(id) as AssetSelection.MapElement
        bus.select(selection)
        return selection
    }

    /** [stem] itself, or else with the first number that makes it unused. */
    private fun freeId(collection: CatalogCollection<*>, stem: String): String {
        val used = collection.ids(document).toSet()
        return (sequenceOf(stem) + generateSequence(2) { it + 1 }.map { "$stem-$it" }).first { it !in used }
    }

    private fun TileRect.movedBy(from: TileCoordinate, to: TileCoordinate): TileRect =
        copy(x = x + to.x - from.x, y = y + to.y - from.y)
}
