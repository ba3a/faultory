package com.faultory.core.screens.worldview

import com.badlogic.gdx.graphics.glutils.ShapeRenderer

class LayerView<C : LayerContext>(private val layers: List<RenderLayer<C>>) {
    fun render(ctx: C) {
        for (layer in layers) {
            layer.prepare(ctx)
        }

        ctx.shapeRenderer.begin(ShapeRenderer.ShapeType.Filled)
        for (layer in layers) {
            layer.drawFill(ctx)
        }
        ctx.shapeRenderer.end()

        ctx.spriteBatch.begin()
        for (layer in layers) {
            layer.drawSprite(ctx)
        }
        ctx.spriteBatch.end()

        ctx.shapeRenderer.begin(ShapeRenderer.ShapeType.Line)
        for (layer in layers) {
            layer.drawLine(ctx)
        }
        ctx.shapeRenderer.end()

        ctx.spriteBatch.begin()
        for (layer in layers) {
            layer.drawText(ctx)
        }
        ctx.spriteBatch.end()
    }
}
