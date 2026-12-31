package com.faultory.core.screens

import com.faultory.core.motion.Fade
import com.faultory.core.theme.UiTheme

/**
 * The curtain between two screens: it closes over the old one, the new one opens behind it, and it
 * opens again. It starts closed, over the first screen of the game.
 */
class ScreenChange(motion: UiTheme.Motion) {
    private val fade = Fade(motion.fadeOutSeconds, motion.fadeInSeconds, position = 1f)
    private var open: (() -> Unit)? = null

    /** True while the old screen goes. It must stand still and take no input. */
    val isLeaving: Boolean get() = open != null

    /** How much of the screen the curtain hides, from 0 to 1. */
    val cover: Float get() = fade.value

    /** Calls [open] once the curtain is closed. The first call wins until then. */
    fun request(open: () -> Unit) {
        if (this.open == null) this.open = open
    }

    fun update(deltaSeconds: Float) {
        fade.update(deltaSeconds, isUp = isLeaving)
        val opening = open?.takeIf { fade.isFull } ?: return
        open = null
        opening()
    }
}
