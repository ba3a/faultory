package com.faultory.core.effects

import com.faultory.core.encounters.CounterKeys
import com.faultory.core.encounters.GameEvent
import kotlinx.serialization.Serializable

/**
 * What the shop floor shows when something happens, authored in `assets/content/effects.json`.
 * An event can start more than one effect.
 */
@Serializable
data class EffectCatalog(
    val effects: List<EffectSpec> = emptyList(),
    val eventEffects: List<EventEffect> = emptyList()
) {
    fun effectsOf(event: GameEvent): List<EffectSpec> = eventEffects
        .filter { it.concerns(event) }
        .mapNotNull { entry -> effects.firstOrNull { it.id == entry.effect } }

    /** The skins that the effects name, each once. */
    fun skinIds(): List<String> = effects.mapNotNull { it.skinId }.distinct().sorted()
}

/** [suffix] narrows the event to one of its breakdowns, such as `quality.good`. */
@Serializable
data class EventEffect(val counterName: String, val effect: String, val suffix: String? = null) {
    fun concerns(event: GameEvent): Boolean {
        if (event.counterName != counterName) return false
        if (suffix.isNullOrBlank()) return true
        val key = "${CounterKeys.key(counterName, GameEvent.ALL_SCOPE)}.$suffix"
        return key in event.counterKeys(GameEvent.ALL_SCOPE)
    }
}

/**
 * One effect. Art of [skin] plays its `idle` clip at its own size, centred on the place, for [seconds].
 * Without that art [flash] and [burst] stand in for it. [bounce] and [cashText] play either way.
 */
@Serializable
data class EffectSpec(
    val id: String,
    val skin: String? = null,
    val seconds: Float = 0.5f,
    val flash: Flash? = null,
    val burst: Burst? = null,
    val bounce: Bounce? = null,
    val cashText: CashText? = null
) {
    val skinId: String? get() = skin?.takeIf(String::isNotBlank)

    /** Until the last part is over. */
    val totalSeconds: Float get() = maxOf(seconds, bounce?.seconds ?: 0f, cashText?.seconds ?: 0f)
}

/** A disc that grows to [radius] world units and fades. */
@Serializable
data class Flash(val color: String, val radius: Float = 24f)

/** Bits that fly apart and shrink. Lengths are in world units; a tile is 40. */
@Serializable
data class Burst(
    val colors: List<String>,
    val bits: Int = 8,
    val size: Float = 6f,
    /** How far a bit flies. */
    val reach: Float = 28f,
    /** How far bits sink by the end, or rise if it is negative. */
    val drop: Float = 0f
)

/** The unit that the event is about hops. */
@Serializable
data class Bounce(val height: Float = 6f, val seconds: Float = 0.3f)

/** The price of the event, which floats up by [rise]. An event that costs nothing shows none. */
@Serializable
data class CashText(
    val gainColor: String,
    val lossColor: String,
    val rise: Float = 36f,
    val seconds: Float = 1f
)
