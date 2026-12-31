package com.faultory.core.theme

/** A part of the interface that may take art, and how the theme holds its skin. */
enum class UiSlot(
    val label: String,
    private val skinOf: UiTheme.Art.() -> String?,
    private val insetsOf: UiTheme.Art.() -> UiTheme.Insets?
) {
    PANEL("panel", { panel.skin }, { panel.insets }),
    BUTTON("button", { button.skin }, { button.insets }),
    CARD("card", { card.skin }, { card.insets }),
    METER("meter", { meter.skin }, { null }),
    METER_FILL("meterFill", { meterFill.skin }, { null }),
    STAR("star", { star.skin }, { null }),
    COIN("coin", { coin.skin }, { null }),
    LOCK("lock", { lock.skin }, { null }),
    MAP_MARKER("mapMarker", { mapMarker.skin }, { null }),
    HINT_POINTER("hintPointer", { hintPointer.skin }, { null }),
    MENU_ROW("menuRow", { menuRow.skin }, { menuRow.insets });

    /** The skin [art] names for this slot, or null for an empty slot. */
    fun skin(art: UiTheme.Art): String? = art.skinOf()?.takeIf(String::isNotBlank)

    /** The nine-patch insets of this slot, or null for a slot whose art is stretched. */
    fun insets(art: UiTheme.Art): UiTheme.Insets? = art.insetsOf()
}

/** The skins the slots name, each once. */
fun UiTheme.Art.skinIds(): List<String> = UiSlot.entries.mapNotNull { it.skin(this) }.distinct().sorted()
