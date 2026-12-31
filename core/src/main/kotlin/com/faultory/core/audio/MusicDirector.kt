package com.faultory.core.audio

import com.faultory.core.motion.Fade

/** Plays one track over and over: it fades in, ends on its own tail, rests, and starts again. */
class MusicDirector(
    private val track: MusicTrack,
    private val output: MusicOutput,
    private val volumes: LayerVolumes
) {
    private val entry = Fade(track.fadeInSeconds, fallSeconds = 0f)
    private val duck = Fade(track.duckSeconds, track.duckSeconds)
    private var restSeconds = 0f

    /** [isDucked] while something wants the player's attention more than the music does. */
    fun update(deltaSeconds: Float, isDucked: Boolean) {
        duck.update(deltaSeconds, isUp = isDucked)
        if (output.isPlaying) {
            entry.update(deltaSeconds, isUp = true)
            output.setVolume(volume())
            restSeconds = track.gapSeconds
            return
        }
        restSeconds -= deltaSeconds
        if (restSeconds > 0f) return
        entry.reset()
        // An output that cannot play is asked again only after another rest.
        restSeconds = track.gapSeconds
        output.play(volume())
    }

    private fun volume(): Float {
        val ducked = 1f - (1f - track.duckedVolume) * duck.value
        return track.volume * volumes.of(SoundLayer.MUSIC) * entry.value * ducked
    }
}
