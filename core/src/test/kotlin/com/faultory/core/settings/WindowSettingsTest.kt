package com.faultory.core.settings

import com.badlogic.gdx.files.FileHandle
import com.faultory.core.save.LocalPlayerPreferencesRepository
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowSettingsTest {
    private val file = Files.createTempDirectory("window").resolve("preferences.json").toFile()
    private val preferences = LocalPlayerPreferencesRepository(handleFactory = { FileHandle(file) })
    private val calls = mutableListOf<String>()

    private fun window(accepts: Boolean = true) = object : GameWindow {
        override fun setFullscreen(isFullscreen: Boolean): Boolean {
            calls += "fullscreen $isFullscreen"
            return accepts
        }

        override fun setVsync(isEnabled: Boolean) {
            calls += "vsync $isEnabled"
        }
    }

    @Test
    fun `the stored settings reach the window at start`() {
        preferences.update { it.copy(isFullscreen = true, isVsyncEnabled = false) }

        WindowSettings(preferences, window()).apply()

        assertEquals(listOf("fullscreen true", "vsync false"), calls)
    }

    @Test
    fun `a refused full screen is not stored`() {
        WindowSettings(preferences, window(accepts = false)).toggleFullscreen()
        assertFalse(preferences.load().isFullscreen)

        WindowSettings(preferences, window()).toggleFullscreen()
        assertTrue(preferences.load().isFullscreen)
    }

    @Test
    fun `a capture run keeps its window and never pauses for lost focus`() {
        preferences.update { it.copy(isFullscreen = true) }
        val settings = WindowSettings(preferences, window = null)

        settings.apply()
        settings.toggleFullscreen()
        settings.toggleVsync()

        assertFalse(settings.pausesOnFocusLoss)
        assertTrue(preferences.load().isFullscreen && preferences.load().isVsyncEnabled)
    }
}
