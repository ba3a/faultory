package com.faultory.core.audio

import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.isCountedAs
import kotlinx.serialization.Serializable

/** What the player can turn up and down on its own. Every sound belongs to one. */
enum class SoundLayer { MUSIC, MACHINERY, WORKERS, INTERFACE }

/**
 * What the interface itself does, as opposed to a [GameEvent]. [COUNT] is a step of a number that
 * counts up, and [STAR] a star that lands.
 */
enum class InterfaceSound { SELECT, PRESS, COUNT, STAR }

/**
 * Every sound of the game and what makes it, authored in `assets/content/sounds.json`.
 *
 * The `volume` of each entry is the premix: the balance inside a layer. The player's settings only
 * scale whole layers. Files on the floor are mono, because only mono can be panned.
 */
@Serializable
data class SoundCatalog(
    val music: MusicTrack? = null,
    val sounds: List<SoundSpec> = emptyList(),
    val loops: List<LoopSpec> = emptyList(),
    val eventSounds: List<EventSound> = emptyList(),
    val interfaceSounds: List<InterfaceSoundCue> = emptyList(),
    val actionCues: List<ActionCue> = emptyList(),
    val actionLoops: List<ActionLoop> = emptyList(),
    val beltLoop: String? = null,
    /** The room itself, heard on the shop floor even while it stands still. */
    val roomLoop: String? = null
) {
    /** The sound of a breakdown goes before that of the whole event. */
    fun soundOf(event: GameEvent): String? = eventSounds
        .filter { event.isCountedAs(it.counterName, it.suffix) }
        .maxByOrNull { it.suffix.orEmpty().length }
        ?.sound

    fun soundOf(moment: InterfaceSound): String? = interfaceSounds.firstOrNull { it.moment == moment }?.sound
}

/**
 * The sound of an event, which its counter name stands for. [suffix] narrows the event to one of its
 * breakdowns, such as `kind.cat`.
 */
@Serializable
data class EventSound(val counterName: String, val sound: String, val suffix: String? = null)

@Serializable
data class InterfaceSoundCue(val moment: InterfaceSound, val sound: String)

/** The loop that an object holds while it plays the sprite action. */
@Serializable
data class ActionLoop(val action: String, val loop: String)

@Serializable
data class MusicTrack(
    val file: String,
    val volume: Float = 1f,
    val fadeInSeconds: Float = 3f,
    /** Silence between two plays, so that a short track does not wear out. */
    val gapSeconds: Float = 0f,
    /** What stays of the music under a menu. */
    val duckedVolume: Float = 0.5f,
    val duckSeconds: Float = 0.6f
)

/** A sound that plays once and always rings out: nothing cuts its tail. */
@Serializable
data class SoundSpec(
    val id: String,
    val layer: SoundLayer,
    /** Variants. The same one never plays twice in a row. */
    val files: List<String>,
    val volume: Float = 1f,
    /** How far the pitch strays from 1, either way. */
    val pitchSpread: Float = 0f,
    /** The share of [volume] that an occasion may lose, so that [volume] stays the loudest. 0.3 is about 3 dB. */
    val volumeSpread: Float = 0f,
    /** The share of occasions that make a sound. */
    val chance: Float = 1f,
    /** Occasions closer together than this make one sound. It also bounds how many play at once. */
    val minGapSeconds: Float = 0f
)

/** A sound that lasts as long as its sources do. All sources share one voice. */
@Serializable
data class LoopSpec(
    val id: String,
    val layer: SoundLayer,
    val file: String,
    val volume: Float = 1f,
    val fadeInSeconds: Float = 0.3f,
    val fadeOutSeconds: Float = 0.6f,
    /** The number of sources that reaches about 70% of the volume. More only approach it. */
    val crowd: Float = 1f
)

/**
 * A sound tied to moments of an animation. A moment is a share of the clip's cycle, so one cue fits
 * clips of any length.
 */
@Serializable
data class ActionCue(
    val action: String,
    val sound: String,
    val moments: List<CueMoment>,
    /** The cycle of an object that is drawn as a shape and has no clip. */
    val cycleSeconds: Float,
    /** One object makes no two sounds closer than this, however short its clip is. */
    val minGapSeconds: Float = 0f
)

/** [phase] runs from 0, where the cycle begins, up to 1. */
@Serializable
data class CueMoment(val phase: Float)
