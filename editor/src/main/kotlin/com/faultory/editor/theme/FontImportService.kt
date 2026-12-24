package com.faultory.editor.theme

import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.name

/** The file that the theme's [file] text names; null when the text cannot be a path. */
fun fontFileIn(assetsRoot: Path, file: String): Path? = try {
    assetsRoot.resolve(file)
} catch (_: InvalidPathException) {
    null
}

/** Copies a font file into the game's assets. */
class FontImportService(private val assetsRoot: Path) {

    /** Whether the import of [source] would overwrite another file. */
    fun replaces(source: Path): Boolean {
        val target = assetsRoot.resolve(pathOf(source))
        return target.exists() && !Files.isSameFile(source, target)
    }

    /** Copies [source] into the assets and returns the path the theme names it by. */
    fun copy(source: Path): String {
        require(source.extension.lowercase() in EXTENSIONS) { "${source.name} is not a .ttf or .otf file" }
        val path = pathOf(source)
        val target = assetsRoot.resolve(path)
        Files.createDirectories(target.parent)
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING)
        return path
    }

    private fun pathOf(source: Path): String = "$FONTS_DIR/${source.name}"

    companion object {
        val EXTENSIONS = listOf("ttf", "otf")
        private const val FONTS_DIR = "fonts"
    }
}
