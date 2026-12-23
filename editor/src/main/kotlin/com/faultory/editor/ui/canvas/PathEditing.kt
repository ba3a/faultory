package com.faultory.editor.ui.canvas

import com.faultory.core.shop.TileCoordinate

/**
 * The gestures on the points of paths, each path named by a [K]. [read] gives the path as the
 * document has it, or null when it is gone, and [store] writes an edited one back.
 */
class PathEditing<K : Any>(
    private val read: (K) -> EditablePath?,
    private val store: (K, EditablePath) -> Unit,
) {
    private var held: Pair<K, Int>? = null

    /** The point of the path [key] that was last taken hold of, while it still exists. */
    fun heldIn(key: K?): Int? = held?.takeIf { (owner, index) ->
        owner == key && index <= (read(owner)?.points?.lastIndex ?: -1)
    }?.second

    fun letGo() {
        held = null
    }

    fun dragPoint(key: K, index: Int): Drag {
        held = key to index
        return Drag({ to -> read(key)?.let { store(key, it.moved(index, to)) } })
    }

    fun dragLine(key: K, from: TileCoordinate): Drag {
        held = null
        val path = checkNotNull(read(key))
        return Drag({ to -> store(key, path.translated(to.x - from.x, to.y - from.y)) })
    }

    /** Adds a point at [tile], into the line it is on or else at the end, and holds it. */
    fun insert(key: K, tile: TileCoordinate): Drag {
        val path = checkNotNull(read(key))
        val index = path.insertionIndex(tile) ?: path.points.size
        store(key, path.inserted(index, tile))
        return dragPoint(key, index)
    }

    /** Starts the new path [key] at [tile]; dragging on gives it its second point at once. */
    fun start(key: K, tile: TileCoordinate): Drag {
        read(key)?.let { store(key, it.withPoints(listOf(tile))) }
        held = key to 0
        return Drag({ to ->
            val path = read(key)
            if (path != null && (path.points.size > 1 || to != tile)) {
                store(key, path.withPoints(listOf(tile, to)))
                held = key to 1
            }
        })
    }

    /** Removes point [index]; returns why not when the path refuses. */
    fun remove(key: K, index: Int): String? {
        val path = read(key) ?: return null
        return when (val removal = path.removed(index)) {
            is PointRemoval.Refused -> removal.reason
            is PointRemoval.Removed -> {
                held = null
                store(key, removal.path)
                null
            }
        }
    }
}
