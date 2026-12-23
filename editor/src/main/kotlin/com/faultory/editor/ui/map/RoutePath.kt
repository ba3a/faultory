package com.faultory.editor.ui.map

import com.faultory.core.factorymap.RouteStop
import com.faultory.core.shop.TileCoordinate
import com.faultory.editor.ui.canvas.EditablePath
import com.faultory.editor.ui.canvas.PointRemoval

/**
 * The path of a route, with what points into it by index. Adding and removing points moves those
 * indices, so every stop stays on its tile.
 */
data class RoutePath(
    override val points: List<TileCoordinate>,
    val stops: List<RouteStop> = emptyList(),
    val loopFromIndex: Int? = null,
) : EditablePath {
    override fun withPoints(points: List<TileCoordinate>) = copy(points = points)

    override fun inserted(index: Int, tile: TileCoordinate) = RoutePath(
        points = super.inserted(index, tile).points,
        stops = stops.map { if (it.pathIndex >= index) it.copy(pathIndex = it.pathIndex + 1) else it },
        loopFromIndex = loopFromIndex?.let { if (it >= index) it + 1 else it },
    )

    override fun removed(index: Int): PointRemoval {
        val removal = super.removed(index)
        return when {
            removal !is PointRemoval.Removed -> removal
            stops.any { it.pathIndex == index } ->
                PointRemoval.Refused("This point has a stop. Remove the stop first.")
            loopFromIndex == index ->
                PointRemoval.Refused("The loop starts at this point. Change loopFromIndex first.")
            else -> PointRemoval.Removed(
                RoutePath(
                    points = removal.path.points,
                    stops = stops.map { if (it.pathIndex > index) it.copy(pathIndex = it.pathIndex - 1) else it },
                    loopFromIndex = loopFromIndex?.let { if (it > index) it - 1 else it },
                )
            )
        }
    }
}
