package com.faultory.core.screens.shopfloor

import com.faultory.core.audio.InterfaceSound
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.theme.UiTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InterfaceMotionTest {
    private val motion = UiTheme.Motion(cashSeconds = 1f, countSeconds = 1f, starSeconds = 1f, popSeconds = 0.5f)
    private val sounds = mutableListOf<InterfaceSound>()

    private fun reveal(stars: Int, count: Int) = ResultsReveal(
        CompletedRunStats(0L, count, 0, stars, stars > 0, emptyList()),
        motion
    ) { sounds += it }

    @Test
    fun `cash rolls to its new value and says which way it goes`() {
        val hud = HudMotion(motion, startCash = 100, startStars = 0) { sounds += it }
        assertEquals(100, hud.shownCash)
        assertEquals(0, hud.cashDirection)

        hud.update(cashNow = 200, starsNow = 0, deltaSeconds = 0.1f)
        hud.update(200, 0, 0.5f)
        assertTrue(hud.shownCash in 101..199, "${hud.shownCash}")
        assertEquals(1, hud.cashDirection)

        hud.update(50, 0, 0.1f)
        hud.update(50, 0, 0.1f)
        assertEquals(-1, hud.cashDirection)
        hud.update(50, 0, 1f)
        assertEquals(50, hud.shownCash)
        assertEquals(0, hud.cashDirection)
    }

    @Test
    fun `a star lands with a sound, and only the first time`() {
        val hud = HudMotion(motion, startCash = 0, startStars = 1) { sounds += it }
        hud.update(0, 1, 0.1f)
        assertEquals(1f, hud.starScale(0))

        hud.update(0, 2, 0.1f)
        assertEquals(motion.popScale, hud.starScale(1))
        hud.update(0, 1, 1f)
        hud.update(0, 2, 0.1f)
        assertEquals(1f, hud.starScale(1))
        assertEquals(listOf(InterfaceSound.STAR), sounds)
    }

    @Test
    fun `the results count first, and then the stars land one at a time`() {
        val reveal = reveal(stars = 2, count = 10)
        assertEquals(0, reveal.count)

        reveal.update(0.5f)
        assertTrue(reveal.count in 1..9)
        assertEquals(0, reveal.stars)
        reveal.update(0.6f)
        assertEquals(10, reveal.count)
        assertEquals(0, reveal.stars)
        reveal.update(1f)
        assertEquals(1, reveal.stars)
        assertFalse(reveal.isOver)
        reveal.update(1f)
        assertEquals(2, reveal.stars)
        assertTrue(reveal.isOver)
        assertEquals(2, sounds.count { it == InterfaceSound.STAR })
    }

    @Test
    fun `results seen before show at once, without a sound`() {
        val reveal = reveal(stars = 3, count = 10)
        reveal.finish()
        reveal.update(0.1f)

        assertTrue(reveal.isOver)
        assertEquals(3, reveal.stars)
        assertEquals(10, reveal.count)
        assertEquals(1f, reveal.starScale(2))
        assertEquals(emptyList(), sounds)
    }
}
