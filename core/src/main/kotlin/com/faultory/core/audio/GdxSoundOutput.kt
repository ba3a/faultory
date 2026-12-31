package com.faultory.core.audio

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.audio.Music
import com.badlogic.gdx.audio.Sound
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.utils.Disposable
import com.badlogic.gdx.utils.GdxRuntimeException

/** Stereo output through LibGDX. A missing or broken file is logged once and stays silent. */
class GdxSoundOutput(catalog: SoundCatalog) : SoundOutput, Disposable {
    private val sounds: Map<String, Sound> = (catalog.sounds.flatMap { it.files } + catalog.loops.map { it.file })
        .distinct()
        .mapNotNull { file -> opened(file, Gdx.audio::newSound)?.let { file to it } }
        .toMap()
    private val music = mutableListOf<Music>()

    override fun play(file: String, volume: Float, pitch: Float, pan: Float, isLooping: Boolean): Long? {
        val sound = sounds[file] ?: return null
        val voice = if (isLooping) sound.loop(volume, pitch, pan) else sound.play(volume, pitch, pan)
        return voice.takeIf { it != NO_VOICE }
    }

    override fun adjust(file: String, voice: Long, volume: Float, pan: Float) {
        sounds[file]?.setPan(voice, pan, volume)
    }

    override fun stop(file: String, voice: Long) {
        sounds[file]?.stop(voice)
    }

    fun music(file: String): MusicOutput {
        val track = opened(file, Gdx.audio::newMusic)?.also(music::add)
        return object : MusicOutput {
            override val isPlaying: Boolean get() = track?.isPlaying == true

            override fun play(volume: Float) {
                track?.volume = volume
                track?.play()
            }

            override fun setVolume(volume: Float) {
                track?.volume = volume
            }
        }
    }

    override fun dispose() {
        sounds.values.forEach(Disposable::dispose)
        music.forEach(Disposable::dispose)
    }

    private fun <T> opened(file: String, open: (FileHandle) -> T): T? = try {
        open(Gdx.files.internal(file))
    } catch (e: GdxRuntimeException) {
        Gdx.app.error("GdxSoundOutput", "Sound file '$file' is missing or broken; it stays silent.", e)
        null
    }

    private companion object {
        const val NO_VOICE = -1L
    }
}
