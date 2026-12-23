package com.faultory.editor.model

import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapBelt
import com.faultory.core.factorymap.MapBuilding
import com.faultory.core.shop.CameraFraming
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.core.shop.tilesThrough
import com.faultory.editor.EditorFixtures
import com.faultory.editor.repository.AssetRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class BeltRouteProposerTest {
    private val grounds = TileRect(0, 0, 20, 12)
    private val from = MapBuilding("a", "maker", TileRect(1, 4, 3, 3), "s")
    private val to = MapBuilding("b", "user", TileRect(12, 4, 3, 3), "s")
    private val map = FactoryMap(
        grounds = grounds,
        camera = CameraFraming(grounds, grounds),
        buildings = listOf(from, to)
    )

    @Test
    fun `a clear gap gives one straight run between the facing sides`() {
        assertEquals(listOf(TileCoordinate(4, 4), TileCoordinate(11, 4)), routeOf(map))
    }

    @Test
    fun `among equally short routes the one with fewest turns wins`() {
        val diagonal = map.copy(buildings = listOf(from, to.copy(area = TileRect(12, 8, 3, 3))))

        val route = routeOf(diagonal)

        assertEquals(3, route.size, "one corner expected: $route")
    }

    @Test
    fun `the route goes round buildings and other belts`() {
        val wall = MapBuilding("wall", "other", TileRect(7, 2, 2, 8), "s")
        val belt = MapBelt("old", "x", "y", listOf(TileCoordinate(5, 1), TileCoordinate(5, 9)))
        val blocked = map.copy(buildings = map.buildings + wall, belts = listOf(belt))

        val tiles = tilesThrough(routeOf(blocked))

        assertTrue(tiles.none { tile -> blocked.buildings.any { tile in it.area } })
        assertTrue(tiles.none { it in tilesThrough(belt.checkpoints) })
        tiles.zipWithNext().forEach { (a, b) ->
            assertEquals(1, kotlin.math.abs(a.x - b.x) + kotlin.math.abs(a.y - b.y))
        }
    }

    @Test
    fun `buildings one tile apart get a one-tile belt`() {
        val close = map.copy(buildings = listOf(from, to.copy(area = TileRect(5, 4, 3, 3))))

        assertEquals(listOf(TileCoordinate(4, 4)), tilesThrough(routeOf(close)))
    }

    @Test
    fun `a walled-off consumer has no route`() {
        val wall = MapBuilding("wall", "other", TileRect(7, 0, 2, 12), "s")

        val walled = map.copy(buildings = map.buildings + wall)

        assertEquals(BeltRoute.NoRoute, BeltRouteProposer.propose(walled, "maker", "user"))
    }

    @Test
    fun `a level without a building is named`() {
        assertEquals(
            BeltRoute.Unplaced("gone"),
            BeltRouteProposer.propose(map, "maker", "gone")
        )
    }

    @Test
    fun `adding the belt of a link adds one entry, and no route changes nothing`() {
        val root = EditorFixtures.copyToTempDir("belt-route-")
        try {
            val document = AssetRepository(root).load().copy(factoryMap = map)

            val added = BeltRouteProposer.addBelt(document, "maker", "user")
            val refused = BeltRouteProposer.addBelt(document, "maker", "gone")

            val belt = added.document.factoryMap.belts.single()
            assertEquals("maker-to-user", belt.id)
            assertEquals(routeOf(map), belt.checkpoints)
            assertSame(document, refused.document)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    private fun routeOf(map: FactoryMap): List<TileCoordinate> =
        (BeltRouteProposer.propose(map, "maker", "user") as BeltRoute.Found).checkpoints
}
