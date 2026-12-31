package com.faultory.core.audio

import kotlin.math.floor

/**
 * Tells when one object's animation passes the phases of its cue.
 *
 * It compares how many cycles the clip has run now and a frame ago, so a slow frame cannot step over
 * a phase, and a clip that has just begun sounds its phase 0.
 */
class CueClock {
    private var action: String? = null
    private var cycles = 0f
    private var sinceLastSeconds = Float.MAX_VALUE

    /** [clipCycles] is null for an object without a clip: the cue's own cycle then runs instead. */
    fun advance(currentAction: String, cue: ActionCue?, clipCycles: Float?, deltaSeconds: Float): Boolean {
        val isNew = action != currentAction
        val before = if (isNew) JUST_BEFORE_START else cycles
        action = currentAction
        sinceLastSeconds += deltaSeconds
        if (cue == null) return false
        cycles = clipCycles ?: if (isNew) 0f else cycles + deltaSeconds / cue.cycleSeconds
        // A clip that restarted under the same action.
        val from = if (cycles < before) JUST_BEFORE_START else before
        if (cue.moments.none { floor(cycles - it.phase) > floor(from - it.phase) }) return false
        if (sinceLastSeconds < cue.minGapSeconds) return false
        sinceLastSeconds = 0f
        return true
    }

    private companion object {
        const val JUST_BEFORE_START = -1e-4f
    }
}
