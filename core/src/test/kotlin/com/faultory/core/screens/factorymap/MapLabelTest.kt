package com.faultory.core.screens.factorymap

import kotlin.test.Test
import kotlin.test.assertEquals

class MapLabelTest {
    private val buildings = MapLayout.of(FIXTURE_MAP, LEVEL_IDS).buildings

    private fun labels(hovered: String? = null, seconds: Float = 0f, card: OpenCard? = null) =
        mapLabels(buildings, hovered, seconds, card)

    @Test
    fun `hover names at once and adds the description after a rest`() {
        assertEquals(
            listOf(MapLabel("a", false), MapLabel("unplaced", false)),
            labels(hovered = "a", seconds = 0.5f)
        )
        assertEquals(
            listOf(MapLabel("a", true), MapLabel("unplaced", false)),
            labels(hovered = "a", seconds = 0.6f)
        )
    }

    @Test
    fun `a card hides only the hover label of its own building`() {
        val card = OpenCard.Level("a")

        assertEquals(listOf(MapLabel("unplaced", false)), labels(hovered = "a", seconds = 1f, card = card))
        assertEquals(
            listOf(MapLabel("locked", true), MapLabel("unplaced", false)),
            labels(hovered = "locked", seconds = 1f, card = card)
        )
    }

    @Test
    fun `an unplaced level stays named with a card open, its own included`() {
        assertEquals(
            listOf(MapLabel("unplaced", false)),
            labels(hovered = "unplaced", seconds = 1f, card = OpenCard.Level("unplaced"))
        )
    }
}
