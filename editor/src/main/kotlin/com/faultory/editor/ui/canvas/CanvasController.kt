package com.faultory.editor.ui.canvas

import com.faultory.core.shop.ScenerySpec
import com.faultory.core.shop.TerrainRegion
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.editor.model.EditorSession
import com.faultory.editor.ui.tree.SelectionBus

/** What the pointer does from a press to its release. */
class Drag(val move: (TileCoordinate) -> Unit, val end: () -> Unit = {})

/**
 * What the tools of a canvas do to the document, in tiles. A press to its release is one history
 * step, and every change selects again, which is what makes the inspector redraw. It also paints the
 * terrain regions of the canvas's [scenery].
 */
abstract class CanvasController(
    protected val session: EditorSession,
    protected val bus: SelectionBus,
) {
    /** The terrain the paint tool lays. */
    var terrain: String? = null

    /** Why the last action did nothing; null when it did something. */
    var message: String? = null
        protected set

    /** What is added to a pointer position, in tiles, before it is cut to a [TileCoordinate]. */
    open val pointerOffset: Float get() = 0f

    /** The rect being painted, shown until the release stores it. */
    var paintPreview: TileRect? = null
        private set

    private var drag: Drag? = null
    protected val document get() = session.document

    /** The scenery that painting changes. */
    protected abstract val scenery: ScenerySpec

    protected abstract fun storeScenery(scenery: ScenerySpec)

    /** Selects what the inspector shows the scenery on. */
    protected abstract fun selectSceneryOwner()

    /** What the current tool takes hold of at [tile], or null to leave the press to the view. */
    protected abstract fun startDrag(tile: TileCoordinate): Drag?

    protected abstract fun removeAt(tile: TileCoordinate)

    protected abstract fun removeSelected()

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
        drag = startDrag(tile)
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

    /** Removes what the tool removes at [tile]. */
    fun secondaryClick(tile: TileCoordinate) {
        if (isHeldByForm()) return
        message = null
        session.history.endEdit()
        removeAt(tile)
    }

    /** Removes what is selected. */
    fun delete() {
        if (isHeldByForm()) return
        message = null
        session.history.endEdit()
        removeSelected()
    }

    /** A drag from [tile] that lays one region of [terrain] on release. */
    protected fun paintTerrain(tile: TileCoordinate): Drag? {
        selectSceneryOwner()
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
                    storeScenery(scenery.copy(regions = scenery.regions + TerrainRegion(rect, painted)))
                }
                paintPreview = null
            },
        )
    }

    /** Removes the topmost terrain region at [tile]. */
    protected fun eraseTerrain(tile: TileCoordinate) {
        val regions = scenery.regions
        val index = regions.indexOfLast { tile in it.area }
        if (index < 0) return
        selectSceneryOwner()
        storeScenery(scenery.copy(regions = regions.filterIndexed { at, _ -> at != index }))
    }

    protected fun announcing(change: () -> Unit) {
        val before = document
        change()
        if (document !== before) bus.select(bus.current)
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
}

/** [stem] itself, or else with the first number that makes it none of [used]. */
fun freeId(used: Collection<String>, stem: String): String {
    val taken = used.toSet()
    return (sequenceOf(stem) + generateSequence(2) { it + 1 }.map { "$stem-$it" }).first { it !in taken }
}
