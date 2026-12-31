package com.faultory.core.motion

import com.badlogic.gdx.math.Interpolation

/**
 * A ramp between 0 and 1 that eases in and out. It can turn round part-way without a jump, because
 * only its position moves and the curve is applied on read.
 */
class Fade(private val riseSeconds: Float, private val fallSeconds: Float, private var position: Float = 0f) {
    val value: Float get() = Interpolation.smooth.apply(position)

    val isSilent: Boolean get() = position <= 0f

    val isFull: Boolean get() = position >= 1f

    fun update(deltaSeconds: Float, isUp: Boolean) {
        val seconds = if (isUp) riseSeconds else fallSeconds
        val step = if (seconds > 0f) deltaSeconds / seconds else 1f
        position = (position + if (isUp) step else -step).coerceIn(0f, 1f)
    }

    fun reset() {
        position = 0f
    }
}
