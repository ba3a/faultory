package com.faultory.core.theme

import com.badlogic.gdx.graphics.Color

/** A theme and the colours drawn from it, each parsed once. */
class ThemeColors(val theme: UiTheme = UiTheme()) {
    private val parsed = HashMap<String, Color>()

    /** The colour of one of [theme]'s texts. The same instance each time: do not change it. */
    operator fun get(text: String): Color = parsed.getOrPut(text) { Color(themeRgba(text)) }

    /** `colors { hud.band }`. */
    inline operator fun invoke(pick: UiTheme.() -> String): Color = get(theme.pick())
}
