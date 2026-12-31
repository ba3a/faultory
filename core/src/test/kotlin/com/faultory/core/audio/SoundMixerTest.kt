package com.faultory.core.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SoundMixerTest {
    private class Voice(val file: String, var volume: Float, var pan: Float, val pitch: Float, val isLooping: Boolean) {
        var isStopped = false
    }

    private val voices = mutableListOf<Voice>()
    private val output = object : SoundOutput {
        override fun play(file: String, volume: Float, pitch: Float, pan: Float, isLooping: Boolean): Long? {
            if (file == BROKEN) return null
            voices += Voice(file, volume, pan, pitch, isLooping)
            return voices.lastIndex.toLong()
        }

        override fun adjust(file: String, voice: Long, volume: Float, pan: Float) {
            voices[voice.toInt()].volume = volume
            voices[voice.toInt()].pan = pan
        }

        override fun stop(file: String, voice: Long) {
            voices[voice.toInt()].isStopped = true
        }
    }
    private var layerVolume = 1f

    private fun mixer(sounds: List<SoundSpec> = emptyList(), loops: List<LoopSpec> = emptyList()) =
        SoundMixer(SoundCatalog(sounds = sounds, loops = loops), output) { layerVolume }

    private fun step(vararg files: String, gap: Float = 0f, chance: Float = 1f) =
        SoundSpec("step", SoundLayer.WORKERS, files.toList(), minGapSeconds = gap, chance = chance, pitchSpread = 0.1f)

    private fun SoundMixer.run(seconds: Float, hold: SoundPlace?) {
        repeat((seconds / FRAME).toInt()) {
            hold?.let { hold("hum", it) }
            update(FRAME)
        }
    }

    @Test
    fun `no variant plays twice in a row, and all of them play`() {
        val mixer = mixer(listOf(step("a", "b", "c")))
        repeat(60) { mixer.play("step") }

        assertEquals(setOf("a", "b", "c"), voices.map { it.file }.toSet())
        voices.zipWithNext { one, next -> assertNotEquals(one.file, next.file) }
        assertTrue(voices.all { it.pitch in 0.9f..1.1f })
    }

    @Test
    fun `volume strays only downwards, by up to its spread`() {
        val mixer = mixer(listOf(step("a").copy(volume = 0.5f, volumeSpread = 0.4f)))
        repeat(200) { mixer.play("step") }

        val volumes = voices.map { it.volume }
        assertTrue(volumes.all { it in 0.3f..0.5f })
        assertTrue(volumes.min() < 0.32f && volumes.max() > 0.48f, "${volumes.min()} ${volumes.max()}")
    }

    @Test
    fun `a crowd of the same sound is thinned, and chance leaves some out`() {
        val gapped = mixer(listOf(step("a", gap = 0.1f)))
        repeat(5) { gapped.play("step") }
        assertEquals(1, voices.size)
        gapped.update(0.1f)
        gapped.play("step")
        assertEquals(2, voices.size)

        voices.clear()
        val rare = mixer(listOf(step("a", chance = 0.3f)))
        repeat(1000) { rare.play("step") }
        assertTrue(voices.size in 200..400, "${voices.size}")
    }

    @Test
    fun `a loop has one voice for all its sources, eases in, and eases out before it stops`() {
        val hum = LoopSpec("hum", SoundLayer.MACHINERY, "hum", fadeInSeconds = 1f, fadeOutSeconds = 1f)
        val mixer = mixer(loops = listOf(hum))
        mixer.hold("hum", SoundPlace(1f, -0.5f))
        mixer.hold("hum", SoundPlace(1f, 0.1f))
        mixer.update(FRAME)
        val voice = voices.single()
        assertTrue(voice.isLooping && voice.volume < 0.01f)
        assertEquals(-0.2f, voice.pan, 0.001f)

        mixer.run(2f, SoundPlace.CENTRE)
        val full = voice.volume
        mixer.run(0.5f, hold = null)
        assertTrue(voice.volume in full * 0.3f..full * 0.7f && !voice.isStopped)

        // A source that comes back part-way through the tail turns it round without a jump.
        val atTurn = voice.volume
        mixer.run(FRAME, SoundPlace.CENTRE)
        assertEquals(atTurn, voice.volume, full * 0.05f)

        mixer.run(2f, hold = null)
        assertTrue(voice.isStopped)
        assertEquals(1, voices.size)
    }

    @Test
    fun `volume follows the player at once and a broken loop is tried once`() {
        val mixer = mixer(loops = listOf(LoopSpec("hum", SoundLayer.MACHINERY, "hum")))
        mixer.run(1f, SoundPlace.CENTRE)
        layerVolume = 0f
        mixer.run(FRAME, SoundPlace.CENTRE)
        assertEquals(0f, voices.single().volume)

        voices.clear()
        mixer(loops = listOf(LoopSpec("hum", SoundLayer.MACHINERY, BROKEN))).run(1f, SoundPlace.CENTRE)
        assertEquals(0, voices.size)
    }

    private companion object {
        const val FRAME = 1f / 60f
        const val BROKEN = "broken"
    }
}
