package com.faultory.core.audio

import com.badlogic.gdx.utils.Disposable
import com.faultory.core.encounters.GameEvent

/** The game's sound, shared by every screen so that the music plays on from one to the next. */
class GameAudio(
    val catalog: SoundCatalog,
    private val output: GdxSoundOutput,
    volumes: LayerVolumes
) : Disposable {
    private val mixer = SoundMixer(catalog, output, volumes)
    private val music = catalog.music?.let { MusicDirector(it, output.music(it.file), volumes) }
    private var isDucked = false

    val player: SoundPlayer get() = mixer

    fun play(sound: InterfaceSound) {
        catalog.soundOf(sound)?.let(mixer::play)
    }

    /** An event that happens at no particular place. */
    fun heard(event: GameEvent) {
        catalog.soundOf(event)?.let(mixer::play)
    }

    /** Lowers the music for this frame. */
    fun duck() {
        isDucked = true
    }

    /** Call once a frame, after the screen has drawn. */
    fun update(deltaSeconds: Float) {
        mixer.update(deltaSeconds)
        music?.update(deltaSeconds, isDucked)
        isDucked = false
    }

    override fun dispose() = output.dispose()
}
