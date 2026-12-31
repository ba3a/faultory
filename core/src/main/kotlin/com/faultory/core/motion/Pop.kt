package com.faultory.core.motion

import com.badlogic.gdx.math.Interpolation

/** The scale of a sign that lands: from [startScale] down to its own size at [progress] 1. */
fun popScale(progress: Float, startScale: Float): Float =
    startScale + (1f - startScale) * Interpolation.pow2Out.apply(progress.coerceIn(0f, 1f))

/** [elapsed] of [seconds] as a share from 0 to 1. A span of no length is over at once. */
fun progressOf(elapsed: Float, seconds: Float): Float =
    if (seconds > 0f) (elapsed / seconds).coerceIn(0f, 1f) else 1f
