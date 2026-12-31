package com.faultory.core.save

import kotlinx.serialization.Serializable

@Serializable
data class PlayerPreferences(
    /** Blank means the fallback language. */
    val localeTag: String = "",
    val hintsEnabled: Boolean = true,
    val isFullscreen: Boolean = false,
    val isVsyncEnabled: Boolean = true,
    /** Whether a running shift pauses when the window loses focus. */
    val pausesOnFocusLoss: Boolean = true,
    /** Key codes by control action, for the actions the player moved off their default key. */
    val keys: Map<String, Int> = emptyMap()
)
