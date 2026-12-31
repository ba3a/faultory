package com.faultory.core.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MusicDirectorTest {
    private var plays = 0
    private var volume = 0f
    private val output = object : MusicOutput {
        override var isPlaying = false
        override fun play(volume: Float) {
            plays++
            isPlaying = true
            this@MusicDirectorTest.volume = volume
        }

        override fun setVolume(volume: Float) {
            this@MusicDirectorTest.volume = volume
        }
    }
    private val track = MusicTrack("m", fadeInSeconds = 1f, gapSeconds = 5f, duckedVolume = 0.4f, duckSeconds = 0.5f)
    private val music = MusicDirector(track, output) { 0.5f }

    private fun run(seconds: Int, isDucked: Boolean = false) = repeat(seconds * 10) { music.update(0.1f, isDucked) }

    @Test
    fun `music fades in, steps back under a menu and returns`() {
        music.update(0.1f, isDucked = false)
        assertEquals(0f, volume)
        run(2)
        assertEquals(0.5f, volume, 0.001f)
        run(1, isDucked = true)
        assertEquals(0.2f, volume, 0.001f)
        run(1)
        assertEquals(0.5f, volume, 0.001f)
    }

    @Test
    fun `an ended track rests before it fades in again`() {
        run(2)
        output.isPlaying = false
        run(4)
        assertEquals(1, plays)
        run(2)
        assertEquals(2, plays)
        assertTrue(volume < 0.5f + 0.001f)
    }
}
