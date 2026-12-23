package com.faultory.core.screens.factorymap

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapLayoutTest {
    private val layout = MapLayout.of(FIXTURE_MAP, LEVEL_IDS)

    @Test
    fun `a level without a building gets a rectangle on the lower edge, above everything`() {
        val box = requireNotNull(layout.building("unplaced"))

        assertEquals(listOf("unplaced"), layout.unplacedLevelIds)
        assertTrue(box.isUnplaced)
        assertEquals(40f, box.bounds.y)
        assertEquals(box.bounds, layout.drawOrder.last().bounds)
        assertEquals(MapTarget.Level("unplaced"), layout.hitTest(box.bounds.centerX(), box.bounds.centerY()))
    }

    @Test
    fun `unplaced rectangles stay inside the grounds, wrapping to further rows`() {
        val many = MapLayout.of(FIXTURE_MAP, List(25) { "level-$it" })

        val bounds = many.buildings.map { it.bounds }
        assertTrue(bounds.all { it.x >= 0f && it.x + it.width <= 60 * 40f })
        assertTrue(bounds.indices.none { i -> bounds.indices.any { i < it && bounds[i].overlaps(bounds[it]) } })
    }

    @Test
    fun `further things draw first and empty ground hits nothing`() {
        val ys = layout.drawOrder.dropLast(1).map { it.bounds.y }

        assertEquals(ys.sortedDescending(), ys)
        assertNull(layout.hitTest(1f, 1300f))
    }

    @Test
    fun `arrows reach the nearest building that way`() {
        assertEquals("locked", layout.neighbour("a", MapDirection.RIGHT))
        assertEquals("a", layout.neighbour("locked", MapDirection.LEFT))
        assertEquals("unplaced", layout.neighbour("a", MapDirection.DOWN))
        assertEquals("a", layout.neighbour("unplaced", MapDirection.UP))
        assertNull(layout.neighbour("unplaced", MapDirection.LEFT))
    }

    @Test
    fun `things riding the ground sort in by their bottom edge, below every unplaced rectangle`() {
        val layout = MapHarness().layout
        val bottom = requireNotNull(layout.building("a")).bounds.y
        val drawn = mutableListOf<String>()

        layout.forEachFarToNear(
            others = listOf("behind" to bottom + 1f, "before" to bottom - 1f, "nearest" to -1000f),
            bottomOf = { it.second },
            onOther = { drawn += it.first }
        ) { item ->
            if (item is MapDrawItem.Building) drawn += item.box.levelId
        }

        assertTrue(drawn.indexOf("behind") < drawn.indexOf("a"))
        assertTrue(drawn.indexOf("before") > drawn.indexOf("started"))
        assertEquals(listOf("before", "nearest", "unplaced"), drawn.takeLast(3))
    }
}
