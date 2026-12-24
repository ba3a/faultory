package com.faultory.core.screens.worldview

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.graphics.ArtFrame
import com.faultory.core.graphics.NinePatchPiece

/**
 * Draws interface art from inside the filled shape pass, at the point of the call. A [LayerView] runs
 * all fills before any sprite, so art drawn as a sprite would cover the fills of the layers above it.
 */
interface ArtPen {
    /** [pieces] of [frame], turned [degrees] about their own middles. A null [tint] draws them as they are. */
    fun draw(frame: ArtFrame, pieces: List<NinePatchPiece>, degrees: Float, tint: Color?)

    /** A frame of [thickness] just inside [area]. */
    fun frame(area: Rectangle, thickness: Float, color: Color)
}

/** Interrupts the filled pass of [shapes] for each piece of art. */
class FillPassPen(private val shapes: ShapeRenderer, private val batch: SpriteBatch) : ArtPen {
    private val part = TextureRegion()

    override fun draw(frame: ArtFrame, pieces: List<NinePatchPiece>, degrees: Float, tint: Color?) {
        shapes.end()
        batch.begin()
        val previous = batch.packedColor
        batch.color = tint ?: Color.WHITE
        for (piece in pieces) {
            part.setRegion(frame.region, piece.sourceX, piece.sourceY, piece.sourceWidth, piece.sourceHeight)
            batch.draw(
                part,
                piece.x,
                piece.y,
                piece.width / 2f,
                piece.height / 2f,
                piece.width,
                piece.height,
                1f,
                1f,
                degrees
            )
        }
        batch.packedColor = previous
        batch.end()
        shapes.begin(ShapeRenderer.ShapeType.Filled)
    }

    override fun frame(area: Rectangle, thickness: Float, color: Color) {
        shapes.color = color
        shapes.rect(area.x, area.y, area.width, thickness)
        shapes.rect(area.x, area.y + area.height - thickness, area.width, thickness)
        shapes.rect(area.x, area.y + thickness, thickness, area.height - 2 * thickness)
        shapes.rect(area.x + area.width - thickness, area.y + thickness, thickness, area.height - 2 * thickness)
    }
}
