package com.faultory.core.theme

import com.faultory.core.TestAssets
import com.faultory.core.assets.AssetPaths
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A theme the game cannot use never stops it: the default takes the place of what is wrong, with a report. */
class UiThemeReadingTest {
    private val reports = mutableListOf<String>()

    private fun read(text: String?): UiTheme =
        readUiTheme({ path -> text.takeIf { path == AssetPaths.uiTheme } }, reports::add)

    @Test
    fun `a colour of the file is the one the game draws with`() {
        val theme = read("""{"hud": {"band": "#102030"}}""")

        assertEquals("#102030", theme.hud.band)
        assertEquals(0x102030FF, themeRgba(theme.hud.band))
        assertEquals(emptyList(), reports)
    }

    @Test
    fun `a scenery colour typed wrong previews as its default`() {
        val typed = UiTheme.Scenery(wall = "#1", missingTerrain = "")

        assertEquals(themeRgba(UiTheme.Scenery().wall), typed.wallRgba())
        assertEquals(themeRgba(UiTheme.Scenery().missingTerrain), typed.missingTerrainRgba())
    }

    @Test
    fun `the shipped theme has nothing to report`() {
        read(TestAssets.root.resolve(AssetPaths.uiTheme).readText())

        assertEquals(emptyList(), reports)
    }

    @Test
    fun `a missing or unreadable theme gives the default look and names the file`() {
        listOf(null, "{", "[]", "7").forEach { text ->
            reports.clear()

            assertEquals(UiTheme(), read(text), "$text")
            assertTrue(AssetPaths.uiTheme in reports.single(), "$reports")
        }
    }

    @Test
    fun `a bad value gives its default and the rest of the file stays`() {
        val bad = mapOf(
            """"hud": {"band": "red", "titleText": "#010203"}""" to "hud.band",
            """"hud": {"band": 5, "titleText": "#010203"}, "map": {"roofs": ["#12"]}""" to "map.roofs",
            """"hud": {"titleText": "#010203"}, "map": {"roofs": []}""" to "map.roofs",
            """"hud": {"titleText": "#010203"}, "font": {"size": 0}""" to "font.size",
            """"hud": {"titleText": "#010203"}, "font": {"size": "big"}""" to "font.size",
            """"hud": {"titleText": "#010203"}, "boot": null""" to "boot",
        )

        bad.forEach { (body, path) ->
            reports.clear()

            val theme = read("{$body}")

            assertEquals("#010203", theme.hud.titleText, body)
            assertEquals(UiTheme().hud.band, theme.hud.band, body)
            assertEquals(UiTheme().map.roofs, theme.map.roofs, body)
            assertEquals(UiTheme().font.size, theme.font.size, body)
            assertTrue(reports.any { "${AssetPaths.uiTheme}: $path " in it }, "$body $reports")
        }
    }
}
