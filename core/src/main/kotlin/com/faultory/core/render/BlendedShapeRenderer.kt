package com.faultory.core.render

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.glutils.ShapeRenderer

/**
 * Shapes that respect the alpha of their colour. A sprite batch turns blending off when it ends, so a
 * plain [ShapeRenderer] after it draws a translucent colour opaque.
 */
class BlendedShapeRenderer : ShapeRenderer() {
    override fun begin(type: ShapeType) {
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        super.begin(type)
    }
}
