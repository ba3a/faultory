package com.faultory.core.save

import kotlinx.serialization.Serializable

/** What the factory map remembers between visits. */
@Serializable
data class MapProgress(
    /** Counts the times the map opened, so that its scenery differs between visits. */
    val visitNumber: Long = 0L,
    /** What the map showed when it was last opened; null until it first was. */
    val seen: MapSeenState? = null
)

/** What on the map changes with the player's results. */
@Serializable
data class MapSeenState(
    /** By level id; a level without stars is left out. */
    val stars: Map<String, Int> = emptyMap(),
    val startedBeltIds: Set<String> = emptySet(),
    val unlockedLevelIds: Set<String> = emptySet()
)
