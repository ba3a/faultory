package com.faultory.core.screens.worldview

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer

/** What every layer of a [LayerView] draws through. */
interface LayerContext {
    val shapeRenderer: ShapeRenderer
    val spriteBatch: SpriteBatch
}

interface RenderLayer<in C : LayerContext> {
    /**
     * Runs before every draw pass. Sprite layers resolve what they will draw here, so the
     * shape layers that suppress themselves for sprite-backed entities see this frame's
     * decision rather than the previous frame's.
     */
    fun prepare(ctx: C) {}
    fun drawFill(ctx: C) {}
    fun drawSprite(ctx: C) {}
    fun drawLine(ctx: C) {}
    fun drawText(ctx: C) {}
}
