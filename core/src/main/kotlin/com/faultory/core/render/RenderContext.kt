package com.faultory.core.render

import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.utils.Disposable

class RenderContext(
    val spriteBatch: SpriteBatch,
    val uiFont: BitmapFont,
    val shapeRenderer: BlendedShapeRenderer
) : Disposable {
    override fun dispose() {
        spriteBatch.dispose()
        uiFont.dispose()
        shapeRenderer.dispose()
    }
}
