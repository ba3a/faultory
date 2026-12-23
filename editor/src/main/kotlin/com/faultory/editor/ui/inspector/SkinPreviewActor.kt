package com.faultory.editor.ui.inspector

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.scenes.scene2d.Actor
import com.faultory.core.graphics.ActionClip
import com.faultory.core.graphics.AnimationPlayer
import com.faultory.core.graphics.AnimationState
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.graphics.SkinDefinition
import com.faultory.core.graphics.SkinFrameResolver
import com.faultory.core.graphics.SkinPartResolver
import com.faultory.core.graphics.SocketPoint
import com.faultory.core.shop.Orientation

class SkinPreviewActor(
    private val atlas: TextureAtlas,
    private val skin: SkinDefinition,
    private val action: String = SpriteAction.IDLE.id,
    private val orientation: Orientation = Orientation.SOUTH,
    private val previewId: String = "skin-preview",
) : Actor() {

    private val clip: ActionClip? = skin.actions[action]
    private val player = AnimationPlayer()
    private var currentState: AnimationState? = null
    private var lastFit: SpritePreviewFit? = null

    /** Drawn as a crosshair so a socket can be positioned against the pose it belongs to. */
    var socketMarker: ((frameIndex: Int) -> SocketPoint?)? = null

    override fun act(delta: Float) {
        super.act(delta)
        if (clip == null) return
        currentState = player.advance(previewId, action, orientation, delta)
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        val clip = clip ?: return
        val state = currentState ?: return
        val frameIndex = player.frameIndexFor(clip, orientation, state.elapsed) ?: return
        val region = clip.frames[orientation]?.getOrNull(frameIndex)?.let(atlas::findRegion) ?: return

        val fit = SpritePreviewFit(region.regionWidth, region.regionHeight, width, height)
        if (fit.isEmpty) return
        lastFit = fit

        // Composited in depth order, exactly as the shop floor draws it, so an author can see
        // whether a socket really lands between the far and near arm before running the game.
        val parts = SkinFrameResolver.resolveExactAction(skin, action, orientation)
            ?.let { SkinPartResolver.resolve(it, frameIndex) }
            .orEmpty()

        // x/y are read here, inside draw(), where they are in batch space; the fit stays local.
        val drawX = x + fit.offsetX
        val drawY = y + fit.offsetY
        val (behind, inFront) = parts.partition { it.depth < SocketPoint.BASE_DEPTH }
        behind.forEach { drawPart(batch, it.regionName, fit, drawX, drawY) }
        batch.draw(region, drawX, drawY, fit.drawWidth, fit.drawHeight)
        inFront.forEach { drawPart(batch, it.regionName, fit, drawX, drawY) }

        socketMarker?.invoke(frameIndex)?.let { drawSocketMarker(batch, it, fit) }
    }

    private fun drawPart(batch: Batch, regionName: String, fit: SpritePreviewFit, drawX: Float, drawY: Float) {
        val region = atlas.findRegion(regionName) ?: return
        batch.draw(region, drawX, drawY, fit.drawWidth, fit.drawHeight)
    }

    private fun drawSocketMarker(batch: Batch, point: SocketPoint, fit: SpritePreviewFit) {
        val centerX = x + fit.localX(point.x)
        val centerY = y + fit.localY(point.y)
        val previous = batch.packedColor
        batch.color = MARKER_COLOR
        batch.draw(WhitePixel.region, centerX - MARKER_ARM, centerY - 0.5f, MARKER_ARM * 2f, 1f)
        batch.draw(WhitePixel.region, centerX - 0.5f, centerY - MARKER_ARM, 1f, MARKER_ARM * 2f)
        batch.packedColor = previous
    }

    /**
     * Converts a click in this actor's own coordinates to sprite-local pixels, so a socket is
     * authored in the same space the runtime resolves it in regardless of preview zoom or where
     * the preview sits on screen.
     *
     * Null before the first draw, or when nothing could be resolved to click on.
     */
    fun spriteLocalPointAt(localX: Float, localY: Float): Pair<Float, Float>? {
        val fit = lastFit ?: return null
        return fit.spriteX(localX) to fit.spriteY(localY)
    }

    private companion object {
        val MARKER_COLOR: Color = Color(1f, 0.35f, 0.25f, 1f)
        const val MARKER_ARM = 4f
    }
}
