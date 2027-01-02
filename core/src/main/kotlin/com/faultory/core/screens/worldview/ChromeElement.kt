package com.faultory.core.screens.worldview

/**
 * One switchable piece of on-screen chrome. Capture mode gates whole layers and a few draw calls
 * mixed into world-content renderers against these; the shipping game never queries them - see
 * [AllVisible].
 */
enum class ChromeElement {
    HUD_BAND,
    BANK_PANEL,
    GRID_LINES,
    PLACEMENT_PREVIEW,
    ORIENTATION_MARKERS,
    RECIPE_INDICATORS,
    REPAIR_PROGRESS,
    UPDATE_COUNTERS,
    HOVER_HIGHLIGHTS,
    FAILURE_BLINK,
    CASH_TEXTS,
    ASSIGNMENT_GLOW,
    HINTS,
    WAVE_LIST,
    WAVE_BANNER,
    DOOR_LIGHT,
    NEW_BADGES,
    ITEM_CARD,
    CONTEXT_MENU,
    MODALS,
    MAP_LABELS,
    MAP_CARD,
    MAP_CONTROLS,
    GAME_MENU,
    DEBUG_OVERLAY
}

/** Answers whether one [ChromeElement] should currently draw. */
fun interface ChromeVisibility {
    fun isVisible(element: ChromeElement): Boolean
}

/** The shipping game's answer: every element is always visible. */
object AllVisible : ChromeVisibility {
    override fun isVisible(element: ChromeElement): Boolean = true
}
