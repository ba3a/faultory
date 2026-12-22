package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import kotlin.test.Test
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
}
