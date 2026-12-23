package com.faultory.core.screens.worldview

import com.faultory.core.graphics.SkinFrameLookup
import com.faultory.core.graphics.SkinRegistry

/** What [TerrainRenderer] and [WallRenderer] need from the screen that draws them. */
interface SceneryRenderContext : LayerContext {
    val frameLookup: SkinFrameLookup
    val skinRegistry: SkinRegistry?
    val delta: Float

    /** The world rectangle the whole screen shows this frame; layers cull to it. */
    val visibleWorld: VisibleWorldRect
}
