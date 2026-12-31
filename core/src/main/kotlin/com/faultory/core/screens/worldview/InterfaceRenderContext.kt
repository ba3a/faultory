package com.faultory.core.screens.worldview

import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.faultory.core.theme.ThemeColors

/** What an interface layer that shows over more than one screen draws through. */
interface InterfaceRenderContext : LayerContext {
    val font: BitmapFont
    val colors: ThemeColors
    val art: InterfaceArt
    val artPen: ArtPen
}
