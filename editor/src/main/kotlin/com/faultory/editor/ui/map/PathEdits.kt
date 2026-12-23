package com.faultory.editor.ui.map

import com.faultory.core.factorymap.RouteStop
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.tilesThrough

/**
 * The path of a belt or a route, with what points into it by index. Adding and removing points moves
 * those indices, so every stop stays on its tile.
 */
data class EditablePath(
    val points: List<TileCoordinate>,
    val stops: List<RouteStop> = emptyList(),
    val loopFromIndex: Int? = null,
) {
    /** Point [index] at [tile]; what stops there moves with it. */
    fun moved(index: Int, tile: TileCoordinate): EditablePath =
        copy(points = points.mapIndexed { at, point -> if (at == index) tile else point })

    fun translated(dx: Int, dy: Int): EditablePath =
        copy(points = points.map { TileCoordinate(it.x + dx, it.y + dy) })

    fun inserted(index: Int, tile: TileCoordinate): EditablePath = EditablePath(
        points = points.toMutableList().apply { add(index, tile) },
        stops = stops.map { if (it.pathIndex >= index) it.copy(pathIndex = it.pathIndex + 1) else it },
        loopFromIndex = loopFromIndex?.let { if (it >= index) it + 1 else it },
    )

    fun removed(index: Int): PointRemoval = when {
        points.size <= MIN_POINTS -> PointRemoval.Refused(
            "A path needs two points. To remove all of it, click its line and press Delete."
        )
        stops.any { it.pathIndex == index } -> PointRemoval.Refused("This point has a stop. Remove the stop first.")
        loopFromIndex == index -> PointRemoval.Refused("The loop starts at this point. Change loopFromIndex first.")
        else -> PointRemoval.Removed(
            EditablePath(
                points = points.filterIndexed { at, _ -> at != index },
                stops = stops.map { if (it.pathIndex > index) it.copy(pathIndex = it.pathIndex - 1) else it },
                loopFromIndex = loopFromIndex?.let { if (it > index) it - 1 else it },
            )
        )
    }

    /** Where a new point at [tile] belongs when it is on the line between two points; else null. */
    fun insertionIndex(tile: TileCoordinate): Int? = (1 until points.size)
        .firstOrNull { tile in tilesThrough(listOf(points[it - 1], points[it])) }

    private companion object {
        const val MIN_POINTS = 2
    }
}

sealed interface PointRemoval {
    data class Removed(val path: EditablePath) : PointRemoval
    data class Refused(val reason: String) : PointRemoval
}
