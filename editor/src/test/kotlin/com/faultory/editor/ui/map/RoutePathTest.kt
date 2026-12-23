package com.faultory.editor.ui.map

import com.faultory.core.factorymap.RouteStop
import com.faultory.core.shop.TileCoordinate
import com.faultory.editor.ui.canvas.PointPath
import com.faultory.editor.ui.canvas.PointRemoval
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class RoutePathTest {
    private val points = listOf(TileCoordinate(0, 0), TileCoordinate(4, 0), TileCoordinate(4, 4))
    private val path = RoutePath(
        points = points,
        stops = listOf(RouteStop(pathIndex = 0), RouteStop(pathIndex = 2)),
        loopFromIndex = 1,
    )

    private fun RoutePath.stopTiles() = stops.map { points[it.pathIndex] }

    @Test
    fun `an inserted point keeps stops and the loop on their tiles`() {
        val edited = path.inserted(1, TileCoordinate(2, 0))

        assertEquals(4, edited.points.size)
        assertEquals(path.stopTiles(), edited.stopTiles())
        assertEquals(points[1], edited.points[edited.loopFromIndex!!])
    }

    @Test
    fun `a removed point keeps stops and the loop on their tiles`() {
        val longer = path.inserted(1, TileCoordinate(2, 0))

        val edited = assertIs<PointRemoval.Removed>(longer.removed(1)).path

        assertEquals(path, edited)
    }

    @Test
    fun `a point with a stop or the loop start stays`() {
        assertIs<PointRemoval.Refused>(path.removed(2))
        assertIs<PointRemoval.Refused>(path.removed(1))
    }

    @Test
    fun `a path keeps two points`() {
        assertIs<PointRemoval.Refused>(PointPath(points.take(2)).removed(0))
    }
}
