package com.faultory.core.screens.factorymap

import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.faultory.core.graphics.SkinFrameLookup
import com.faultory.core.graphics.SkinRegistry
import com.faultory.core.screens.worldview.ArtPen
import com.faultory.core.screens.worldview.FillPassPen
import com.faultory.core.screens.worldview.InterfaceArt
import com.faultory.core.screens.worldview.InterfaceRenderContext
import com.faultory.core.screens.worldview.SceneryRenderContext
import com.faultory.core.screens.worldview.VisibleWorldRect
import com.faultory.core.theme.ThemeColors

class MapRenderContext(
    override val shapeRenderer: ShapeRenderer,
    override val spriteBatch: SpriteBatch,
    override val font: BitmapFont,
    override val frameLookup: SkinFrameLookup,
    override val skinRegistry: SkinRegistry?,
    override val colors: ThemeColors,
    override val art: InterfaceArt = InterfaceArt()
) : SceneryRenderContext, InterfaceRenderContext {
    override val artPen: ArtPen = FillPassPen(shapeRenderer, spriteBatch)
    /** Lives as long as this context; whoever drops the context disposes them. */
    val graphics = MapGraphics()
    override var delta: Float = 0f
    override val visibleWorld = VisibleWorldRect()
    val glyphs = GlyphLayout()
}
