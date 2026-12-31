package com.faultory.core.motion

import com.badlogic.gdx.math.Interpolation
import kotlin.math.roundToInt

/** A number that rolls to its new value within [seconds]. It starts on [start] without a roll. */
class RollingCount(private val seconds: Float, start: Int) {
    private var from = start.toFloat()
    private var target = start
    private var elapsed = seconds

    /** What to show now. */
    val shown: Int get() = exact.roundToInt()

    /** 1 while it rolls up, -1 while it rolls down, and 0 at rest. */
    val direction: Int get() = if (progress >= 1f) 0 else target.compareTo(from)

    private val progress: Float get() = progressOf(elapsed, seconds)

    private val exact: Float get() = from + (target - from) * Interpolation.pow2Out.apply(progress)

    fun update(value: Int, deltaSeconds: Float) {
        elapsed += deltaSeconds
        if (value == target) return
        from = exact
        target = value
        elapsed = 0f
    }
}
