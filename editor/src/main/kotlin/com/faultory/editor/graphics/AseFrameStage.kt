package com.faultory.editor.graphics

import com.faultory.editor.graphics.ase.AseDecoder
import com.faultory.editor.graphics.ase.AseImage
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlin.io.path.nameWithoutExtension

/**
 * Turns an Aseprite file into the numbered PNGs the rest of the import already understands.
 *
 * Each tag becomes one run of frames named `<tag>_<n>.png`, so a tag named `walk_north` lands in
 * the walk/north cell the same way `walk_north1.png` would. A file without tags is one run named
 * after the file. Frames outside every tag are not imported: tagging is how the artist says which
 * frames are an animation.
 *
 * The PNGs are written outside `raw-art`, like [FrameMirrorService]'s flipped frames, so the
 * wipe-and-renumber rules of [FrameImportService] keep a single owner. Each file stages into a
 * fresh directory under [root].
 */
class AseFrameStage(private val root: () -> Path) {

    fun stage(file: Path): List<Path> {
        val animation = AseDecoder.read(file)
        val directory = Files.createTempDirectory(root(), "ase-")
        val runs = if (animation.tags.isEmpty()) {
            listOf(file.nameWithoutExtension to animation.frames)
        } else {
            animation.tags.map { tag -> tag.name to animation.frames.subList(tag.from, tag.to + 1) }
        }
        return runs.flatMapIndexed { runIndex, (name, frames) ->
            // Two tags may share a name; their own subdirectory keeps the frames from overwriting.
            val runDirectory = Files.createDirectories(directory.resolve(runIndex.toString()))
            val stem = safeStem(name)
            frames.mapIndexed { index, frame ->
                runDirectory.resolve("${stem}_${index + 1}.png").also { write(frame, it) }
            }
        }
    }

    private fun write(frame: AseImage, target: Path) {
        val image = BufferedImage(frame.width, frame.height, BufferedImage.TYPE_INT_ARGB)
        image.setRGB(0, 0, frame.width, frame.height, frame.pixels, 0, frame.width)
        check(ImageIO.write(image, "png", target.toFile())) { "No PNG writer available" }
    }

    /** A tag name is free text; the stem must be a file name and still parse as a stem. */
    private fun safeStem(name: String): String =
        name.replace(UNSAFE_CHARACTERS, "_").ifBlank { "frames" }

    companion object {
        private val UNSAFE_CHARACTERS = Regex("""[^A-Za-z0-9_\- ]""")

        /** Stages under one temp directory per editor process, removed when the process exits. */
        val default: AseFrameStage by lazy {
            val directory = createTempDirectory("faultory-ase-stage")
            Runtime.getRuntime().addShutdownHook(Thread { directory.toFile().deleteRecursively() })
            AseFrameStage { directory }
        }

        fun isAseprite(file: Path): Boolean =
            file.fileName.toString().substringAfterLast('.', "").lowercase() in EXTENSIONS

        private val EXTENSIONS = setOf("ase", "aseprite")
    }
}
