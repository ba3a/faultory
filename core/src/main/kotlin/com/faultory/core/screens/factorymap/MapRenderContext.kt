package com.faultory.core.screens.factorymap

import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.faultory.core.graphics.SkinFrameLookup
import com.faultory.core.graphics.SkinRegistry
import com.faultory.core.screens.worldview.SceneryRenderContext
import com.faultory.core.screens.worldview.VisibleWorldRect

class MapRenderContext(
    override val shapeRenderer: ShapeRenderer,
    override val spriteBatch: SpriteBatch,
    val font: BitmapFont,
    override val frameLookup: SkinFrameLookup,
    override val skinRegistry: SkinRegistry?,
    val graphics: MapGraphics
) : SceneryRenderContext {
    override var delta: Float = 0f
    override val visibleWorld = VisibleWorldRect()
    val glyphs = GlyphLayout()
}
