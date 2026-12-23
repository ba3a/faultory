package com.faultory.editor.ui.canvas

import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.tilesThrough

/** The points of a path on a canvas. A path with more to it than points keeps that in step with them. */
interface EditablePath {
    val points: List<TileCoordinate>

    /** The path through [points], with everything else as it was. */
    fun withPoints(points: List<TileCoordinate>): EditablePath

    fun moved(index: Int, tile: TileCoordinate): EditablePath =
        withPoints(points.mapIndexed { at, point -> if (at == index) tile else point })

    fun translated(dx: Int, dy: Int): EditablePath =
        withPoints(points.map { TileCoordinate(it.x + dx, it.y + dy) })

    fun inserted(index: Int, tile: TileCoordinate): EditablePath =
        withPoints(points.toMutableList().apply { add(index, tile) })

    fun removed(index: Int): PointRemoval = if (points.size <= MIN_POINTS) {
        PointRemoval.Refused("A path needs two points. To remove all of it, click its line and press Delete.")
    } else {
        PointRemoval.Removed(withPoints(points.filterIndexed { at, _ -> at != index }))
    }

    /** Where a new point at [tile] belongs when it is on the line between two points; else null. */
    fun insertionIndex(tile: TileCoordinate): Int? = (1 until points.size)
        .firstOrNull { tile in tilesThrough(listOf(points[it - 1], points[it])) }

    private companion object {
        const val MIN_POINTS = 2
    }
}

/** A path that is its points alone. */
data class PointPath(override val points: List<TileCoordinate>) : EditablePath {
    override fun withPoints(points: List<TileCoordinate>) = PointPath(points)
}

sealed interface PointRemoval {
    data class Removed(val path: EditablePath) : PointRemoval
    data class Refused(val reason: String) : PointRemoval
}

/** What of a path a tile is on. */
sealed interface PathHit {
    data class Point(val index: Int) : PathHit

    /** The line between the points. */
    data object Line : PathHit

    companion object {
        fun of(points: List<TileCoordinate>, tile: TileCoordinate): PathHit? = when {
            tile in points -> Point(points.lastIndexOf(tile))
            tile in tilesThrough(points) -> Line
            else -> null
        }
    }
}
