package com.faultory.editor.graphics.ase

import java.io.IOException

/**
 * An Aseprite file flattened to what the editor imports: one composited image per frame, plus the
 * named frame ranges the artist tagged.
 *
 * @property width canvas width in pixels
 * @property height canvas height in pixels
 * @property frames one image per frame, in order
 * @property tags the tagged frame ranges, in file order; empty when the artist set none
 */
class AseAnimation(
    val width: Int,
    val height: Int,
    val frames: List<AseImage>,
    val tags: List<AseTag>,
)

/**
 * One composited frame: [pixels] holds `width * height` straight-alpha ARGB values, row by row from
 * the top-left corner - the layout `BufferedImage.TYPE_INT_ARGB` takes.
 */
class AseImage(val width: Int, val height: Int, val pixels: IntArray, val durationMs: Int) {
    init {
        require(pixels.size == width * height) { "Expected ${width * height} pixels, had ${pixels.size}" }
    }
}

/** A named run of frames, [from]..[to] inclusive and 0-based. */
data class AseTag(val name: String, val from: Int, val to: Int)

/** An `.ase` file that is malformed, or that uses a feature the editor cannot import. */
class AseFormatException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Like `require`, but a failed [condition] is a bad file: throws [AseFormatException]. */
internal inline fun checkFormat(condition: Boolean, message: () -> String) {
    if (!condition) throw AseFormatException(message())
}
