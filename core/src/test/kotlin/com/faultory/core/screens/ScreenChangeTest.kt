package com.faultory.core.screens

import com.faultory.core.theme.UiTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScreenChangeTest {
    private val change = ScreenChange(UiTheme.Motion(fadeOutSeconds = 0.2f, fadeInSeconds = 0.2f))
    private val opened = mutableListOf<String>()

    @Test
    fun `the first screen comes out of the curtain`() {
        assertEquals(1f, change.cover)
        change.update(0.1f)
        assertTrue(change.cover in 0.4f..0.6f)
        change.update(0.1f)
        assertEquals(0f, change.cover)
    }

    @Test
    fun `the next screen opens once, behind a closed curtain`() {
        change.update(1f)
        change.request { opened += "map" }
        change.request { opened += "shop" }
        assertTrue(change.isLeaving)

        change.update(0.1f)
        assertEquals(emptyList(), opened)
        change.update(0.1f)
        assertEquals(listOf("map"), opened)
        assertEquals(1f, change.cover)
        assertFalse(change.isLeaving)
        change.update(0.2f)
        assertEquals(0f, change.cover)
        assertEquals(listOf("map"), opened)
    }

    @Test
    fun `a screen that opens the next one at once is not lost`() {
        change.request { change.request { opened += "second" } }
        change.update(0.1f)
        assertTrue(change.isLeaving)
        change.update(0.1f)
        assertEquals(listOf("second"), opened)
    }

    @Test
    fun `no fade time still changes the screen`() {
        val instant = ScreenChange(UiTheme.Motion(fadeOutSeconds = 0f, fadeInSeconds = 0f))
        instant.update(0.1f)
        assertEquals(0f, instant.cover)
        instant.request { opened += "map" }
        instant.update(0.1f)
        assertEquals(listOf("map"), opened)
    }
}
