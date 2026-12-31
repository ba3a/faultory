package com.faultory.core.screens.shopfloor

import com.faultory.core.audio.InterfaceSound
import com.faultory.core.motion.RollingCount
import com.faultory.core.motion.popScale
import com.faultory.core.motion.progressOf
import com.faultory.core.theme.UiTheme

/** What moves in the HUD: the cash rolls to its new value, and a star lands when its goal is reached. */
class HudMotion(
    private val motion: UiTheme.Motion,
    startCash: Int,
    startStars: Int,
    private val onSound: (InterfaceSound) -> Unit
) {
    private val cash = RollingCount(motion.cashSeconds, startCash)
    private var stars = startStars

    /** Quality can take the stars back and give them again, which is no news. */
    private var mostStars = startStars
    private var sinceStar = motion.popSeconds

    val shownCash: Int get() = cash.shown

    /** 1 while cash comes in, -1 while it goes out, and 0 at rest. */
    val cashDirection: Int get() = cash.direction

    fun update(cashNow: Int, starsNow: Int, deltaSeconds: Float) {
        cash.update(cashNow, deltaSeconds)
        sinceStar += deltaSeconds
        stars = starsNow
        if (starsNow <= mostStars) return
        mostStars = starsNow
        sinceStar = 0f
        onSound(InterfaceSound.STAR)
    }

    /** The scale of the star at [index], counted from 0. */
    fun starScale(index: Int): Float =
        if (index == stars - 1) popScale(progressOf(sinceStar, motion.popSeconds), motion.popScale) else 1f
}
