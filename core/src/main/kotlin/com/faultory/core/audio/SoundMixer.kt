package com.faultory.core.audio

import com.badlogic.gdx.Gdx
import com.faultory.core.motion.Fade
import com.faultory.core.scenery.PositionHash
import kotlin.math.exp
import kotlin.math.sqrt

/** Where a sound is heard: how much of it, and on which side. */
data class SoundPlace(val gain: Float, val pan: Float) {
    companion object {
        val CENTRE = SoundPlace(gain = 1f, pan = 0f)
    }
}

/** What a screen asks for. */
interface SoundPlayer {
    fun play(soundId: String, place: SoundPlace = SoundPlace.CENTRE)

    /** Adds a source to a loop for this frame. A loop without a source fades out. */
    fun hold(loopId: String, place: SoundPlace = SoundPlace.CENTRE)
}

/**
 * Turns requests into voices: picks variants, eases loops in and out, and applies the player's
 * layers. Variation is a hash of a counter, never a random, so a capture take sounds the same.
 */
class SoundMixer(
    catalog: SoundCatalog,
    private val output: SoundOutput,
    private val volumes: LayerVolumes
) : SoundPlayer {
    private val shots = catalog.sounds.associate { it.id to Shot(it) }
    private val loops = catalog.loops.associate { it.id to Loop(it) }
    private val unknownIds = mutableSetOf<String>()

    override fun play(soundId: String, place: SoundPlace) {
        val shot = shots[soundId] ?: return reportUnknown(soundId)
        if (place.gain > 0f) shot.play(place)
    }

    override fun hold(loopId: String, place: SoundPlace) {
        val loop = loops[loopId] ?: return reportUnknown(loopId)
        loop.hold(place)
    }

    /** Call once a frame, after the screen has asked for its loops. */
    fun update(deltaSeconds: Float) {
        shots.values.forEach { it.sinceLastSeconds += deltaSeconds }
        loops.values.forEach { it.update(deltaSeconds) }
    }

    private fun reportUnknown(id: String) {
        if (unknownIds.add(id)) Gdx.app?.error(LOG_TAG, "Sound '$id' is not in the catalog; it stays silent.")
    }

    private inner class Shot(private val spec: SoundSpec) {
        var sinceLastSeconds = Float.MAX_VALUE
        private var occasions = 0
        private var lastFile = -1

        fun play(place: SoundPlace) {
            if (sinceLastSeconds < spec.minGapSeconds || spec.files.isEmpty()) return
            occasions++
            if (vary(CHANCE) >= spec.chance) return
            sinceLastSeconds = 0f
            lastFile = nextFile()
            output.play(
                file = spec.files[lastFile],
                volume = spec.volume * (1f - spec.volumeSpread * vary(VOLUME)) * volumes.of(spec.layer) * place.gain,
                pitch = 1f + spec.pitchSpread * (2f * vary(PITCH) - 1f),
                pan = place.pan,
                isLooping = false
            )
        }

        /** Any variant but the last one. */
        private fun nextFile(): Int {
            val count = spec.files.size
            if (count == 1 || lastFile < 0) return (vary(FILE) * count).toInt()
            return (lastFile + 1 + (vary(FILE) * (count - 1)).toInt()) % count
        }

        private fun vary(aspect: Int): Float =
            PositionHash.unitFloat(seed = 0L, salt = spec.id.hashCode(), x = occasions, y = aspect)
    }

    private inner class Loop(private val spec: LoopSpec) {
        private val fade = Fade(spec.fadeInSeconds, spec.fadeOutSeconds)
        private var voice: Long? = null
        private var isBroken = false

        /** Unrelated noises add up by power, and [LoopSpec.crowd] keeps a full floor from drowning the rest. */
        private var heldPower = 0f
        private var heldPan = 0f
        private var level = 0f
        private var pan = 0f

        fun hold(place: SoundPlace) {
            val power = place.gain * place.gain
            heldPower += power
            heldPan += power * place.pan
        }

        fun update(deltaSeconds: Float) {
            val isHeld = heldPower > 0f
            if (isHeld) follow(deltaSeconds)
            heldPower = 0f
            heldPan = 0f
            fade.update(deltaSeconds, isUp = isHeld)

            val playing = voice
            when {
                fade.isSilent -> {
                    playing?.let { output.stop(spec.file, it) }
                    voice = null
                }
                playing != null -> output.adjust(spec.file, playing, volume(), pan)
                !isBroken -> {
                    voice = output.play(spec.file, volume(), pitch = 1f, pan = pan, isLooping = true)
                    isBroken = voice == null
                }
            }
        }

        /** Glides to the sources, so that one coming or going does not click. A new loop starts there. */
        private fun follow(deltaSeconds: Float) {
            val share = if (fade.isSilent) 1f else 1f - exp(-deltaSeconds / GLIDE_SECONDS)
            level += (sqrt(heldPower / (heldPower + spec.crowd)) - level) * share
            pan += (heldPan / heldPower - pan) * share
        }

        private fun volume(): Float = spec.volume * volumes.of(spec.layer) * level * fade.value
    }

    private companion object {
        const val LOG_TAG = "SoundMixer"
        const val GLIDE_SECONDS = 0.1f
        const val CHANCE = 0
        const val PITCH = 1
        const val FILE = 2
        const val VOLUME = 3
    }
}
