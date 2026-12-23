package com.faultory.core.screens.factorymap

import kotlin.test.Test
import kotlin.test.assertEquals

class MapSignsTest {
    private val playable = card("a")

    @Test
    fun `locked, playable and recommended buildings differ by their signs`() {
        assertEquals(setOf(MapSign.LOCK), signsOf(card("a", isLocked = true)))
        assertEquals(setOf(MapSign.STAR_SLOTS), signsOf(playable))
        assertEquals(
            setOf(MapSign.STAR_SLOTS, MapSign.MARKER, MapSign.PULSING_OUTLINE),
            signsOf(playable.copy(isRecommended = true))
        )
    }

    @Test
    fun `an unfinished shift adds the in-progress sign`() {
        assertEquals(
            setOf(MapSign.STAR_SLOTS, MapSign.IN_PROGRESS),
            signsOf(card("a", hasUnfinishedShift = true))
        )
    }
}
