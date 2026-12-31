package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.i18n.useShippedTexts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HudButtonLayoutTest {
    @Test
    fun `buttons lie in the HUD band without overlapping each other or the quality meter`() {
        val bounds = HudRenderer.visibleButtons(isShiftStarted = false).map(HudRenderer::buttonBounds)

        bounds.forEachIndexed { index, button ->
            assertTrue(button.y >= GameConfig.virtualHeight - GameConfig.hudHeight)
            assertTrue(button.x > QualityMeter.bounds().let { it.x + it.width })
            bounds.drop(index + 1).forEach { assertFalse(button.overlaps(it)) }
        }
    }

    @Test
    fun `the start shift button shows during prep only`() {
        assertTrue(HudButton.START_SHIFT in HudRenderer.visibleButtons(isShiftStarted = false))
        assertFalse(HudButton.START_SHIFT in HudRenderer.visibleButtons(isShiftStarted = true))
    }

    @Test
    fun `the gauges lie in the HUD band side by side, with the stars on their goals`() {
        val gauges = listOf(GoalBar.bounds(), QualityMeter.bounds(), ShiftClock.bounds())
        gauges.forEach { assertTrue(it.y >= GameConfig.virtualHeight - GameConfig.hudHeight) }
        gauges.forEachIndexed { index, gauge -> gauges.drop(index + 1).forEach { assertFalse(gauge.overlaps(it)) } }

        val goals = GoalBar.bounds()
        assertEquals(
            listOf(goals.x + goals.width / 4f, goals.x + goals.width / 2f, goals.x + goals.width),
            GoalBar.starXs(LevelStarThresholds(5, 10, 20))
        )
    }

    @Test
    fun `the clock rounds up, so it reads zero only at the end`() {
        useShippedTexts()

        assertEquals("Shift 1:01", ShiftClock.label(60.2f))
        assertEquals("Shift 0:01", ShiftClock.label(0.1f))
        assertEquals("Shift 0:00", ShiftClock.label(0f))
    }
}
