package com.faultory.core.settings

import com.badlogic.gdx.Gdx
import com.faultory.core.config.UiMetrics
import com.faultory.core.save.PlayerPreferencesRepository

/** The window the game runs in. */
interface GameWindow {
    /** False when the display refused. */
    fun setFullscreen(isFullscreen: Boolean): Boolean

    fun setVsync(isEnabled: Boolean)
}

object GdxGameWindow : GameWindow {
    override fun setFullscreen(isFullscreen: Boolean): Boolean = if (isFullscreen) {
        Gdx.graphics.setFullscreenMode(Gdx.graphics.displayMode)
    } else {
        Gdx.graphics.setWindowedMode(UiMetrics.windowWidth, UiMetrics.windowHeight)
    }

    override fun setVsync(isEnabled: Boolean) = Gdx.graphics.setVSync(isEnabled)
}

/**
 * What the player can change about the window. A null [window] is not the player's to change: capture
 * mode films in one of a fixed size, often without focus.
 */
class WindowSettings(
    private val preferences: PlayerPreferencesRepository,
    private val window: GameWindow?
) {
    val isAdjustable: Boolean get() = window != null

    val isFullscreen: Boolean get() = preferences.load().isFullscreen
    val isVsyncEnabled: Boolean get() = preferences.load().isVsyncEnabled
    val pausesOnFocusLoss: Boolean get() = isAdjustable && preferences.load().pausesOnFocusLoss

    /** Brings the window to the stored settings, at start. */
    fun apply() {
        if (window == null) return
        val stored = preferences.load()
        if (stored.isFullscreen) window.setFullscreen(true)
        window.setVsync(stored.isVsyncEnabled)
    }

    /** Stored only when the display followed, so the setting never says what the window is not. */
    fun toggleFullscreen() {
        val target = !isFullscreen
        if (window?.setFullscreen(target) == true) preferences.update { it.copy(isFullscreen = target) }
    }

    fun toggleVsync() {
        if (window == null) return
        window.setVsync(preferences.update { it.copy(isVsyncEnabled = !it.isVsyncEnabled) }.isVsyncEnabled)
    }

    fun togglePauseOnFocusLoss() {
        preferences.update { it.copy(pausesOnFocusLoss = !it.pausesOnFocusLoss) }
    }
}
