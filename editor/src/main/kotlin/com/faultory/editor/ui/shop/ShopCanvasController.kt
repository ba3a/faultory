package com.faultory.editor.ui.shop

import com.faultory.core.scenery.WallRing
import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.ScenerySpec
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TilePin
import com.faultory.core.shop.TileRect
import com.faultory.core.shop.WallPin
import com.faultory.core.shop.tilesThrough
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.shopSceneryExtent
import com.faultory.editor.ui.canvas.CanvasController
import com.faultory.editor.ui.canvas.Drag
import com.faultory.editor.ui.canvas.EditablePath
import com.faultory.editor.ui.canvas.PathEditing
import com.faultory.editor.ui.canvas.PathHit
import com.faultory.editor.ui.canvas.PointPath
import com.faultory.editor.ui.canvas.dragRect
import com.faultory.editor.ui.canvas.freeId
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.SelectionBus

enum class ShopTool(val label: String) {
    SELECT("Select and move"),
    DRAW_BELT("Draw belt"),
    PAINT_TERRAIN("Paint terrain"),
    PIN_TILE("Pin tile"),
    PIN_WALL("Pin wall"),
    AREAS("Floor and camera"),
}

/** The rects the [ShopTool.AREAS] tool edits, one at a time because they may coincide. */
enum class ShopArea(val label: String) {
    FLOOR("Floor"),
    CAMERA_REST("Camera rest"),
    CAMERA_LIMIT("Camera limit");

    fun of(blueprint: ShopBlueprint): TileRect = when (this) {
        FLOOR -> blueprint.floor
        CAMERA_REST -> blueprint.camera.rest
        CAMERA_LIMIT -> blueprint.camera.limit
    }

    fun store(blueprint: ShopBlueprint, rect: TileRect): ShopBlueprint = when (this) {
        FLOOR -> blueprint.copy(floor = rect)
        CAMERA_REST -> blueprint.copy(camera = blueprint.camera.copy(rest = rect))
        CAMERA_LIMIT -> blueprint.copy(camera = blueprint.camera.copy(limit = rect))
    }
}

/**
 * What the tools of the shop canvas do to the selected blueprint. A belt is no [AssetSelection]: the
 * blueprint stays selected, and the selected belt and point are kept here.
 */
class ShopCanvasController(
    session: EditorSession,
    bus: SelectionBus = SelectionBus,
) : CanvasController(session, bus) {
    var tool = ShopTool.SELECT
        set(value) {
            field = value
            message = null
        }

    var area = ShopArea.FLOOR

    /** The ground tile the tile pin tool places. */
    var tileId: String? = null

    /** The wall piece the wall pin tool places. */
    var wallId: String? = null

    /** A belt of one blueprint: another blueprint may use the same id. */
    private data class BeltKey(val shopAssetPath: String, val beltId: String)

    private val paths = PathEditing(::pathOf, ::storePath)
    private var held: BeltKey? = null

    /** The asset path of the selected blueprint. */
    val shopAssetPath: String? get() = (bus.current as? AssetSelection.Blueprint)?.shopAssetPath

    val blueprint: ShopBlueprint? get() = shopAssetPath?.let { document.blueprints[it] }

    private val selectedKey: BeltKey?
        get() = held?.takeIf { it.shopAssetPath == shopAssetPath && pathOf(it) != null }

    val selectedBelt: String? get() = selectedKey?.beltId

    /** The point of the selected belt that Delete removes. */
    val selectedPoint: Int? get() = paths.heldIn(selectedKey)

    /** A tile pin sits on a vertex of the dual grid, so its tool takes the nearest one. */
    override val pointerOffset: Float get() = if (tool == ShopTool.PIN_TILE) HALF_TILE else 0f

    override val scenery: ScenerySpec get() = checkNotNull(blueprint).scenery

    override fun storeScenery(scenery: ScenerySpec) = editBlueprint { it.copy(scenery = scenery) }

    /** The blueprint is selected already. */
    override fun selectSceneryOwner() = Unit

    fun tileChoices(): List<String> {
        val ids = document.tileCatalog.tiles.map { it.id }
        tileId = tileId?.takeIf { it in ids } ?: ids.firstOrNull()
        return ids
    }

    fun wallChoices(): List<String> {
        val ids = document.wallCatalog.walls.map { it.id }
        wallId = wallId?.takeIf { it in ids } ?: ids.firstOrNull()
        return ids
    }

    override fun startDrag(tile: TileCoordinate): Drag? {
        val blueprint = blueprint ?: return null
        return when (tool) {
            ShopTool.SELECT -> pressSelect(tile)
            ShopTool.DRAW_BELT -> pressDraw(tile)
            ShopTool.PAINT_TERRAIN -> paintTerrain(tile)
            ShopTool.PIN_TILE -> pinTile(blueprint, tile)
            ShopTool.PIN_WALL -> pinWall(blueprint, tile)
            ShopTool.AREAS -> pressArea(blueprint, tile)
        }
    }

    /** Removes the belt point, or in a paint or pin tool the topmost region or the pin, at [tile]. */
    override fun removeAt(tile: TileCoordinate) {
        if (blueprint == null) return
        when (tool) {
            ShopTool.PAINT_TERRAIN -> eraseTerrain(tile)
            ShopTool.PIN_TILE -> storeScenery(
                scenery.copy(tilePins = scenery.tilePins.filterNot { it.x == tile.x && it.y == tile.y })
            )
            ShopTool.PIN_WALL -> storeScenery(
                scenery.copy(wallPins = scenery.wallPins.filterNot { it.x == tile.x && it.y == tile.y })
            )
            ShopTool.SELECT, ShopTool.DRAW_BELT, ShopTool.AREAS -> removePointAt(tile)
        }
    }

    /** Removes the selected belt point, or else the selected belt. */
    override fun removeSelected() {
        val key = selectedKey ?: return
        val index = selectedPoint
        // Only a tile of the line selects a belt without a point, so Delete on a point of a belt
        // with no such tile removes all of it.
        val points = checkNotNull(beltOf(key)).checkpoints
        if (index != null && (points.size > 2 || tilesThrough(points).any { it !in points })) {
            message = paths.remove(key, index)
            return
        }
        held = null
        paths.letGo()
        val belt = beltOf(key) ?: return
        editBlueprint { blueprint -> blueprint.copy(conveyorBelts = blueprint.conveyorBelts - belt) }
    }

    private fun removePointAt(tile: TileCoordinate) {
        val (key, hit) = pick(tile) ?: return
        if (hit !is PathHit.Point) return
        held = key
        message = paths.remove(key, hit.index)
    }

    /** The belt on [tile]: the selected one before the others, and a point before a line. */
    private fun pick(tile: TileCoordinate): Pair<BeltKey, PathHit>? {
        val path = shopAssetPath ?: return null
        // As beltOf, only the first belt of an id: the key of another one would edit the first.
        val belts = blueprint?.conveyorBelts.orEmpty().distinctBy { it.id }
        val hits = belts.sortedByDescending { it.id == selectedBelt }
            .mapNotNull { belt -> PathHit.of(belt.checkpoints, tile)?.let { BeltKey(path, belt.id) to it } }
        val selected = hits.firstOrNull { it.first == selectedKey }
        return selected ?: hits.firstOrNull { it.second is PathHit.Point } ?: hits.firstOrNull()
    }

    private fun pressSelect(tile: TileCoordinate): Drag? {
        paths.letGo()
        val hit = pick(tile)
        held = hit?.first
        return hit?.let { (key, on) ->
            if (on is PathHit.Point) paths.dragPoint(key, on.index) else paths.dragLine(key, tile)
        }
    }

    private fun pressDraw(tile: TileCoordinate): Drag {
        val hit = pick(tile)
        val on = hit?.second
        if (on is PathHit.Point) {
            held = hit.first
            return paths.dragPoint(hit.first, on.index)
        }
        selectedKey?.let { return paths.insert(it, tile) }
        if (hit != null) {
            held = hit.first
            return paths.dragLine(hit.first, tile)
        }
        return startBelt(tile)
    }

    private fun startBelt(tile: TileCoordinate): Drag {
        val ids = checkNotNull(blueprint).conveyorBelts.map { it.id }
        val key = BeltKey(checkNotNull(shopAssetPath), freeId(ids, "belt"))
        held = key
        editBlueprint { it.copy(conveyorBelts = it.conveyorBelts + ConveyorBelt(key.beltId, listOf(tile))) }
        return paths.start(key, tile)
    }

    private fun pinTile(blueprint: ShopBlueprint, vertex: TileCoordinate): Drag? {
        tileChoices()
        val id = tileId
        if (id == null) {
            message = "Add a ground tile first."
            return null
        }
        if (!shopSceneryExtent(blueprint).expandedBy(1).contains(vertex.x, vertex.y)) {
            message = "That point is outside the scenery that the camera can show."
            return null
        }
        val pins = blueprint.scenery.tilePins.replacing(TilePin(vertex.x, vertex.y, id)) {
            it.x == vertex.x && it.y == vertex.y
        }
        storeScenery(blueprint.scenery.copy(tilePins = pins))
        return Drag({})
    }

    private fun pinWall(blueprint: ShopBlueprint, cell: TileCoordinate): Drag? {
        wallChoices()
        val id = wallId
        if (id == null) {
            message = "Add a wall piece first."
            return null
        }
        if (WallRing.segmentAt(blueprint.floor, cell.x, cell.y) == null) {
            message = "A wall pin goes on the ring of cells just outside the floor."
            return null
        }
        val pins = blueprint.scenery.wallPins.replacing(WallPin(cell.x, cell.y, id)) {
            it.x == cell.x && it.y == cell.y
        }
        storeScenery(blueprint.scenery.copy(wallPins = pins))
        return Drag({})
    }

    /** This list with [pin] in place of the pins at its place, or added when there is none. */
    private fun <T> List<T>.replacing(pin: T, isSamePlace: (T) -> Boolean): List<T> {
        val index = indexOfFirst(isSamePlace)
        if (index < 0) return this + pin
        return filterNot(isSamePlace).toMutableList().apply { add(index, pin) }
    }

    private fun pressArea(blueprint: ShopBlueprint, tile: TileCoordinate): Drag? {
        val edited = area
        return dragRect(edited.of(blueprint), tile) { next -> editBlueprint { edited.store(it, next) } }
    }

    private fun beltOf(key: BeltKey): ConveyorBelt? =
        document.blueprints[key.shopAssetPath]?.conveyorBelts?.firstOrNull { it.id == key.beltId }

    private fun pathOf(key: BeltKey): EditablePath? = beltOf(key)?.let { PointPath(it.checkpoints) }

    private fun storePath(key: BeltKey, path: EditablePath) {
        val belt = beltOf(key) ?: return
        editBlueprint { blueprint ->
            val belts = blueprint.conveyorBelts.toMutableList()
            belts[belts.indexOf(belt)] = belt.copy(checkpoints = path.points)
            blueprint.copy(conveyorBelts = belts)
        }
    }

    private fun editBlueprint(change: (ShopBlueprint) -> ShopBlueprint) {
        val path = shopAssetPath ?: return
        val current = document.blueprints[path] ?: return
        announcing { session.updateBlueprint(path, change(current)) }
    }

    private companion object {
        const val HALF_TILE = 0.5f
    }
}
