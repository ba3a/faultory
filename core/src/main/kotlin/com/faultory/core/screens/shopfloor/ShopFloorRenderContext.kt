package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.faultory.core.graphics.ProductOrientationMemory
import com.faultory.core.graphics.SkinFrameLookup
import com.faultory.core.graphics.SkinRegistry
import com.faultory.core.screens.worldview.ArtPen
import com.faultory.core.screens.worldview.FillPassPen
import com.faultory.core.screens.worldview.InterfaceArt
import com.faultory.core.screens.worldview.InterfaceRenderContext
import com.faultory.core.screens.worldview.SceneryRenderContext
import com.faultory.core.screens.worldview.VisibleWorldRect
import com.faultory.core.theme.ThemeColors

class ShopFloorRenderContext(
    override val shapeRenderer: ShapeRenderer,
    override val spriteBatch: SpriteBatch,
    override val font: BitmapFont,
    /** For titles and the numbers that matter most. */
    val largeFont: BitmapFont,
    override val colors: ThemeColors,
    override val frameLookup: SkinFrameLookup,
    override val skinRegistry: SkinRegistry? = null,
    val productOrientations: ProductOrientationMemory = ProductOrientationMemory(),
    override var delta: Float = 0f,
    override val art: InterfaceArt = InterfaceArt()
) : SceneryRenderContext, InterfaceRenderContext {
    override val artPen: ArtPen = FillPassPen(shapeRenderer, spriteBatch)
    val titleLayout = GlyphLayout()
    val hintLayout = GlyphLayout()

    /**
     * This frame's resolved snapshot of the shop floor. Set at the top of
     * [com.faultory.core.screens.ShopFloorScreen] render, before any layer runs, exactly as [delta]
     * is — every reader is a [ShopFloorLayer] and layers only run through [ShopFloorView.render].
     */
    lateinit var frame: ShopFloorFrame

    /**
     * The world rectangle the whole virtual screen shows this frame, refreshed from the camera's
     * render pose before any layer runs. World layers cull to it and paint backgrounds over it.
     */
    override val visibleWorld: VisibleWorldRect = VisibleWorldRect()
}
