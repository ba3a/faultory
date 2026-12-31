package com.faultory.core.render

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.glutils.HdpiUtils
import com.badlogic.gdx.graphics.glutils.ShapeRenderer

/** Covers the whole window, its letterbox bars too, with [color] at the opacity [cover]. */
fun BlendedShapeRenderer.drawCurtain(color: Color, cover: Float) {
    if (cover <= 0f) return
    val width = Gdx.graphics.width
    val height = Gdx.graphics.height
    HdpiUtils.glViewport(0, 0, width, height)
    projectionMatrix = projectionMatrix.setToOrtho2D(0f, 0f, width.toFloat(), height.toFloat())
    begin(ShapeRenderer.ShapeType.Filled)
    setColor(color.r, color.g, color.b, cover)
    rect(0f, 0f, width.toFloat(), height.toFloat())
    end()
}
