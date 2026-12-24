package com.faultory.editor.validation

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.g2d.TextureAtlas.TextureAtlasData
import com.badlogic.gdx.utils.GdxRuntimeException
import com.faultory.core.theme.UiSlot
import com.faultory.core.theme.UiTheme
import com.faultory.editor.graphics.SkinStateService
import java.nio.file.Path
import kotlin.io.path.isRegularFile

/** Nine-patch insets are not negative and fit every frame of their slot's skin. */
internal fun insetIssues(art: UiTheme.Art, assetsRoot: Path): List<ValidationIssue> =
    UiSlot.entries.flatMap { slot -> insetIssues(slot, art, assetsRoot) }

private fun insetIssues(slot: UiSlot, art: UiTheme.Art, assetsRoot: Path): List<ValidationIssue> {
    val insets = slot.insets(art) ?: return emptyList()
    val field = "art.${slot.label}.insets"
    fun error(message: String) = ValidationIssue(Severity.ERROR, "${slot.label}: $message", fieldName = field)

    if (listOf(insets.left, insets.right, insets.top, insets.bottom).any { it < 0 }) {
        return listOf(error("insets must not be negative"))
    }
    val frames = slot.skin(art)?.let { frameSizes(it, assetsRoot) }.orEmpty()
    val width = frames.minOfOrNull { it.first } ?: return emptyList()
    val height = frames.minOf { it.second }
    return listOfNotNull(
        error("left and right insets are wider than the $width px frame")
            .takeIf { insets.left + insets.right > width },
        error("top and bottom insets are taller than the $height px frame")
            .takeIf { insets.top + insets.bottom > height }
    )
}

/** Width and height of each frame the skin names; a skin or atlas not on disk has none. */
private fun frameSizes(skinId: String, assetsRoot: Path): List<Pair<Int, Int>> {
    val skin = SkinStateService(assetsRoot).load(skinId) ?: return emptyList()
    val atlas = assetsRoot.resolve(skin.atlas)
    if (!atlas.isRegularFile()) return emptyList()
    val names = skin.actions.values.flatMap { it.frames.values.flatten() }.toSet()
    val data = try {
        TextureAtlasData(FileHandle(atlas.toFile()), FileHandle(atlas.parent.toFile()), false)
    } catch (_: GdxRuntimeException) {
        // The animation grid reports the atlas itself.
        return emptyList()
    }
    return data.regions.filter { it.name in names }.map { it.width to it.height }
}
