package com.faultory.core.screens.worldview

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.faultory.core.graphics.SkinFrameLookup
import com.faultory.core.graphics.SkinRegistry
import com.faultory.core.scenery.SceneryContent
import com.faultory.core.scenery.SceneryLayout
import com.faultory.core.shop.ScenerySpec
import com.faultory.core.shop.TileRect
import kotlin.test.Test

class SceneryRendererContextTest {
    /** A context that is not the shop floor's; drawing tools need a GL context, so none are built. */
    private object OtherScreenContext : SceneryRenderContext {
        override val shapeRenderer: ShapeRenderer get() = error("nothing draws in prepare")
        override val spriteBatch: SpriteBatch get() = error("nothing draws in prepare")
        override val frameLookup = SkinFrameLookup({ null })
        override val skinRegistry: SkinRegistry? = null
        override val delta = 0f
        override val visibleWorld = VisibleWorldRect()
    }

    @Test
    fun `the scenery renderers prepare against any scenery context`() {
        val layout = SceneryLayout.build(
            ScenerySpec(), TileRect(0, 0, 4, 4), emptySet(), SceneryContent(), TileRect(-2, -2, 8, 8)
        )
        val layers: List<RenderLayer<SceneryRenderContext>> =
            listOf(TerrainRenderer(layout, emptyList()), WallRenderer(layout, emptyList(), Color.GRAY))

        layers.forEach { it.prepare(OtherScreenContext) }
    }
}
