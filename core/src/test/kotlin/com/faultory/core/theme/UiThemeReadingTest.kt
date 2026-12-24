package com.faultory.core.theme

import com.faultory.core.assets.AssetPaths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The game stops on a theme it cannot draw with, and says which file it is. */
class UiThemeReadingTest {
    @Test
    fun `a colour of the file is the one the game draws with`() {
        val theme = readUiTheme { path -> """{"hud": {"band": "#102030"}}""".takeIf { path == AssetPaths.uiTheme } }

        assertEquals("#102030", theme.hud.band)
        assertEquals(0x102030FF, themeRgba(theme.hud.band))
    }

    @Test
    fun `a missing theme stops with the file's name`() {
        val failure = assertFailsWith<IllegalStateException> { readUiTheme { null } }

        assertNamesFile(failure)
    }

    @Test
    fun `a broken theme stops with the file's name`() {
        val broken = listOf(
            "{",
            """{"hud": {"band": "red"}}""",
            """{"map": {"roofs": ["#12"]}}""",
            """{"map": {"roofs": []}}""",
            """{"font": {"size": 0}}""",
        )

        broken.forEach { text ->
            assertNamesFile(assertFailsWith<IllegalStateException>(text) { readUiTheme { text } })
        }
    }

    private fun assertNamesFile(failure: Throwable) {
        assertTrue(AssetPaths.uiTheme in failure.message.orEmpty(), failure.message)
    }
}
