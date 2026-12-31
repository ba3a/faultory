package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Interpolation
import com.faultory.core.audio.InterfaceSound
import com.faultory.core.motion.popScale
import com.faultory.core.motion.progressOf
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.theme.UiTheme
import kotlin.math.roundToInt

/** The order in which the results show: the count first, then the stars one at a time. */
class ResultsReveal(
    private val run: CompletedRunStats,
    private val motion: UiTheme.Motion,
    private val onSound: (InterfaceSound) -> Unit
) {
    private var elapsed = 0f

    /** The products that count for stars, as far as they are counted out. */
    var count: Int = 0
        private set

    /** The stars that have landed. */
    var stars: Int = 0
        private set

    /** True once everything shows. */
    val isOver: Boolean get() = elapsed >= landingAt(run.starsEarned)

    fun update(deltaSeconds: Float) {
        elapsed += deltaSeconds
        val counted = run.countedProducts * Interpolation.pow2Out.apply(progressOf(elapsed, motion.countSeconds))
        val nextCount = counted.roundToInt()
        val nextStars = (1..run.starsEarned).count { elapsed >= landingAt(it) }
        if (nextCount > count) onSound(InterfaceSound.COUNT)
        if (nextStars > stars) onSound(InterfaceSound.STAR)
        count = nextCount
        stars = nextStars
    }

    /** Shows everything at once, for results that the player has seen before. */
    fun finish() {
        elapsed = landingAt(run.starsEarned) + motion.popSeconds
        count = run.countedProducts
        stars = run.starsEarned
    }

    /** The scale of the star at [index], counted from 0. */
    fun starScale(index: Int): Float =
        popScale(progressOf(elapsed - landingAt(index + 1), motion.popSeconds), motion.popScale)

    private fun landingAt(star: Int): Float = motion.countSeconds + star * motion.starSeconds
}
