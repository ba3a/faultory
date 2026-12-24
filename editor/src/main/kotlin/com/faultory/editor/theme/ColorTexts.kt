package com.faultory.editor.theme

import com.badlogic.gdx.graphics.Color
import com.faultory.core.scenery.SceneryColor
import com.faultory.core.theme.UiTheme
import kotlin.math.roundToInt

private const val CHANNEL_MAX = 255
private const val OPAQUE = "FF"

/** `#RRGGBB`, or `#RRGGBBAA` for a colour that is not opaque. */
fun colorText(color: Color): String {
    val hex = listOf(color.r, color.g, color.b, color.a)
        .joinToString("") { "%02X".format((it * CHANNEL_MAX).roundToInt()) }
    return "#" + if (hex.endsWith(OPAQUE)) hex.dropLast(OPAQUE.length) else hex
}

/** The colour of [text]; null while it is not one. */
fun colorOf(text: String): Color? = SceneryColor.parseOrNull(text)?.let(::Color)

/** [text], or [default] while an edit leaves it no colour: what draws a preview must not fail on it. */
fun colorTextOr(text: String, default: String): String = if (SceneryColor.parseOrNull(text) == null) default else text

/** The theme's scenery colours, as safe to draw with while they are being typed. */
fun UiTheme.drawableScenery(): UiTheme.Scenery {
    val defaults = UiTheme.Scenery()
    return UiTheme.Scenery(
        wall = colorTextOr(scenery.wall, defaults.wall),
        missingTerrain = colorTextOr(scenery.missingTerrain, defaults.missingTerrain)
    )
}

/** The theme's colour for an actor or prop whose own is none. */
fun UiTheme.missingMapColor(): Color = colorOf(colorTextOr(map.missingColor, UiTheme.FactoryMap().missingColor))!!
