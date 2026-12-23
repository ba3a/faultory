package com.faultory.core.save

import kotlinx.serialization.Serializable

@Serializable
data class PlayerPreferences(
    /** Blank means the fallback language. */
    val localeTag: String = "",
    val hintsEnabled: Boolean = true
)
