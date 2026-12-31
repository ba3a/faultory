package com.faultory.core.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CueClockTest {
    private val walk = ActionCue("walk", "step", moments = listOf(CueMoment(0f), CueMoment(0.5f)), cycleSeconds = 1f)

    @Test
    fun `a step sounds on the frame that passes its phase, however long the frames are`() {
        for (frame in listOf(0.01f, 0.13f, 0.3f)) {
            val clock = CueClock()
            val heardAt = generateSequence(0f) { it + frame }.takeWhile { it < 3f }
                .filter { clock.advance("walk", walk, it, frame) }.toList()

            assertEquals(6, heardAt.size, "$heardAt")
            heardAt.forEachIndexed { index, at -> assertTrue(at - index * 0.5f in -0.001f..frame, "$heardAt") }
        }
    }

    @Test
    fun `starting again sounds the first step again, and standing still nothing`() {
        val clock = CueClock()
        assertTrue(clock.advance("walk", walk, 0f, FRAME))
        assertFalse(clock.advance("idle", null, 0f, FRAME))
        assertFalse(clock.advance("idle", null, 0.5f, FRAME))
        assertTrue(clock.advance("walk", walk, 0f, FRAME))
        assertFalse(clock.advance("walk", walk, 0f, FRAME))
    }

    @Test
    fun `an object without a clip keeps the time of the cue`() {
        val clock = CueClock()
        assertEquals(6, (0 until 299).count { clock.advance("walk", walk, null, 0.01f) })
    }

    @Test
    fun `a very short clip does not chatter`() {
        val clock = CueClock()
        val slowed = walk.copy(minGapSeconds = 0.5f)
        val heard = (0 until 200).count { clock.advance("walk", slowed, it * 0.05f, 0.01f) }
        assertTrue(heard in 3..5, "$heard")
    }

    private companion object {
        const val FRAME = 1f / 60f
    }
}
