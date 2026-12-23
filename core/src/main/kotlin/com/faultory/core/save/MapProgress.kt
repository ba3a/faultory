package com.faultory.core.save

import kotlinx.serialization.Serializable

/** What the factory map remembers between visits. */
@Serializable
data class MapProgress(
    /** Counts the times the map opened, so that its scenery differs between visits. */
    val visitNumber: Long = 0L
)
