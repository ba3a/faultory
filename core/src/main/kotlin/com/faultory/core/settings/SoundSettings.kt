package com.faultory.core.settings

import com.faultory.core.audio.LayerVolumes
import com.faultory.core.audio.SoundLayer
import com.faultory.core.save.PlayerPreferences
import com.faultory.core.save.PlayerPreferencesRepository

/** How loud the player wants the game: one step for all of it and one for each layer. */
class SoundSettings(private val preferences: PlayerPreferencesRepository) : LayerVolumes {
    /** Kept in memory, because the mixer reads it for every voice in every frame. */
    private var stored: PlayerPreferences = preferences.load()

    val overallPercent: Int get() = stored.overallVolume.coerceIn(0, MAX_PERCENT)

    fun percentOf(layer: SoundLayer): Int =
        (stored.layerVolumes[layer.name] ?: DEFAULT_LAYER_PERCENT).coerceIn(0, MAX_PERCENT)

    fun stepOverall(step: Int) {
        val next = stepped(overallPercent, step)
        stored = preferences.update { it.copy(overallVolume = next) }
    }

    fun step(layer: SoundLayer, step: Int) {
        val next = stepped(percentOf(layer), step)
        stored = preferences.update { it.copy(layerVolumes = it.layerVolumes + (layer.name to next)) }
    }

    override fun of(layer: SoundLayer): Float = loudness(overallPercent) * loudness(percentOf(layer))

    /** Past full comes mute, so that a click alone reaches every value. */
    private fun stepped(percent: Int, step: Int): Int = (percent / STEP_PERCENT + step).mod(STEP_COUNT) * STEP_PERCENT

    /** Hearing is not linear: a square makes each step sound about as big as the next. */
    private fun loudness(percent: Int): Float = (percent / MAX_PERCENT.toFloat()).let { it * it }

    private companion object {
        const val MAX_PERCENT = 100
        const val STEP_PERCENT = 10
        const val STEP_COUNT = MAX_PERCENT / STEP_PERCENT + 1
        const val DEFAULT_LAYER_PERCENT = 80
    }
}
