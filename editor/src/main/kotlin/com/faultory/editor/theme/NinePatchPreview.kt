package com.faultory.editor.theme

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.utils.Disposable
import com.badlogic.gdx.utils.GdxRuntimeException
import com.faultory.core.graphics.ArtFrame
import com.faultory.core.graphics.NinePatchLayout
import com.faultory.core.graphics.SkinArtSource
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.theme.UiSlot
import com.faultory.core.theme.UiTheme
import com.faultory.editor.graphics.SkinStateService
import com.kotcrab.vis.ui.widget.VisLabel
import com.kotcrab.vis.ui.widget.VisTable
import java.nio.file.Path
import kotlin.io.path.isRegularFile

/** Each nine-patch slot's idle frame at several sizes, cut as the game cuts it. */
class NinePatchPreview(private val assetsRoot: Path) : Disposable {
    val actor = VisTable()

    private val skins = SkinStateService(assetsRoot)
    private val atlases = HashMap<String, TextureAtlas?>()

    fun show(art: UiTheme.Art) {
        actor.clear()
        dispose()
        val source = SkinArtSource(skins::load, ::atlas) {}
        UiSlot.entries.forEach { slot ->
            val insets = slot.insets(art) ?: return@forEach
            val skinId = slot.skin(art) ?: return@forEach
            actor.add(VisLabel(slot.label)).left().pad(PAD)
            actor.add(sizesOf(source.frame(skinId, SpriteAction.IDLE.id, 0f), skinId, insets)).left().row()
        }
    }

    private fun sizesOf(frame: ArtFrame?, skinId: String, insets: UiTheme.Insets): Actor {
        if (frame == null) return VisLabel("'$skinId' has no idle art yet.")
        val sizes = VisTable()
        SIZES.forEach { (width, height) -> sizes.add(Patch(frame, insets)).size(width, height).pad(PAD) }
        return sizes
    }

    override fun dispose() {
        atlases.values.forEach { it?.dispose() }
        atlases.clear()
    }

    private fun atlas(path: String): TextureAtlas? = atlases.getOrPut(path) {
        val file = assetsRoot.resolve(path)
        if (!file.isRegularFile()) return@getOrPut null
        try {
            TextureAtlas(FileHandle(file.toFile()))
        } catch (_: GdxRuntimeException) {
            null
        }
    }

    private class Patch(private val frame: ArtFrame, private val insets: UiTheme.Insets) : Actor() {
        private val part = TextureRegion()

        override fun draw(batch: Batch, parentAlpha: Float) {
            val area = Rectangle(x, y, width, height)
            for (piece in NinePatchLayout.pieces(frame.width, frame.height, insets, area)) {
                part.setRegion(frame.region, piece.sourceX, piece.sourceY, piece.sourceWidth, piece.sourceHeight)
                batch.draw(part, piece.x, piece.y, piece.width, piece.height)
            }
        }
    }

    private companion object {
        const val PAD = 6f
        val SIZES = listOf(48f to 32f, 160f to 48f, 320f to 120f)
    }
}
