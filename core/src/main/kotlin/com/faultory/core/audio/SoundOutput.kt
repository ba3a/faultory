package com.faultory.core.audio

/** Plays files. Pan runs from -1 (left) to 1 (right). */
interface SoundOutput {
    /** The voice, or null when the file cannot be played. */
    fun play(file: String, volume: Float, pitch: Float, pan: Float, isLooping: Boolean): Long?

    fun adjust(file: String, voice: Long, volume: Float, pan: Float)

    fun stop(file: String, voice: Long)
}

interface MusicOutput {
    val isPlaying: Boolean

    fun play(volume: Float)

    fun setVolume(volume: Float)
}

/** How loud the player wants a layer, from 0 to 1. */
fun interface LayerVolumes {
    fun of(layer: SoundLayer): Float
}
