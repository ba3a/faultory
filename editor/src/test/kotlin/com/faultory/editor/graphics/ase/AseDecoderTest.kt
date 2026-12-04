package com.faultory.editor.graphics.ase

import com.faultory.editor.graphics.ase.AseFileBuilder.Companion.LAYER_BACKGROUND
import com.faultory.editor.graphics.ase.AseFileBuilder.Companion.LAYER_REFERENCE
import com.faultory.editor.graphics.ase.AseFileBuilder.Companion.LAYER_VISIBLE
import com.faultory.editor.graphics.ase.AseFileBuilder.Companion.indexedCel
import com.faultory.editor.graphics.ase.AseFileBuilder.Companion.layer
import com.faultory.editor.graphics.ase.AseFileBuilder.Companion.linkedCel
import com.faultory.editor.graphics.ase.AseFileBuilder.Companion.palette
import com.faultory.editor.graphics.ase.AseFileBuilder.Companion.rgbaCel
import com.faultory.editor.graphics.ase.AseFileBuilder.Companion.tags
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AseDecoderTest {

    private val red = 0xFFFF0000.toInt()
    private val green = 0xFF00FF00.toInt()
    private val blue = 0xFF0000FF.toInt()

    @Test
    fun `decodes an RGBA frame pixel for pixel`() {
        val pixels = intArrayOf(red, green, blue, 0)
        val bytes = AseFileBuilder()
            .frame(layer("body"), rgbaCel(0, 2, 2, pixels), durationMs = 120)
            .build()

        val animation = AseDecoder.decode(bytes)

        assertEquals(1, animation.frames.size)
        assertContentEquals(pixels, animation.frames.single().pixels)
        assertEquals(120, animation.frames.single().durationMs)
    }

    @Test
    fun `places a cel at its offset and clips it to the canvas`() {
        val bytes = AseFileBuilder()
            .frame(layer("body"), rgbaCel(0, 2, 1, intArrayOf(red, green), x = 1, y = 1))
            .build()

        val frame = AseDecoder.decode(bytes).frames.single()

        assertContentEquals(intArrayOf(0, 0, 0, red), frame.pixels)
    }

    @Test
    fun `stacks layers bottom to top and leaves hidden and reference layers out`() {
        val bytes = AseFileBuilder()
            .frame(
                layer("bottom"),
                layer("hidden", flags = 0),
                layer("reference", flags = LAYER_VISIBLE or LAYER_REFERENCE),
                layer("top"),
                rgbaCel(0, 2, 2, IntArray(4) { red }),
                rgbaCel(1, 2, 2, IntArray(4) { green }),
                rgbaCel(2, 2, 2, IntArray(4) { green }),
                rgbaCel(3, 1, 1, intArrayOf(blue)),
            )
            .build()

        val frame = AseDecoder.decode(bytes).frames.single()

        assertContentEquals(intArrayOf(blue, red, red, red), frame.pixels)
    }

    @Test
    fun `a hidden group hides the layers inside it`() {
        val bytes = AseFileBuilder()
            .frame(
                layer("group", flags = 0, type = 1),
                layer("inside", childLevel = 1),
                layer("outside"),
                rgbaCel(1, 2, 2, IntArray(4) { red }),
                rgbaCel(2, 1, 1, intArrayOf(green)),
            )
            .build()

        val frame = AseDecoder.decode(bytes).frames.single()

        assertContentEquals(intArrayOf(green, 0, 0, 0), frame.pixels)
    }

    @Test
    fun `applies layer and cel opacity`() {
        val bytes = AseFileBuilder()
            .frame(layer("ghost", opacity = 128), rgbaCel(0, 1, 1, intArrayOf(red), opacity = 255))
            .build()

        val pixel = AseDecoder.decode(bytes).frames.single().pixels[0]

        assertEquals(128, pixel ushr 24)
        assertEquals(0xFF0000, pixel and 0xFFFFFF)
    }

    @Test
    fun `resolves indexed pixels through the palette and keeps the background layer opaque`() {
        val bytes = AseFileBuilder(colorDepth = 8, transparentIndex = 0)
            .frame(
                palette(listOf(blue, red)),
                layer("background", flags = LAYER_VISIBLE or LAYER_BACKGROUND),
                layer("ink"),
                indexedCel(0, 2, 2, byteArrayOf(0, 0, 0, 0)),
                indexedCel(1, 2, 2, byteArrayOf(1, 0, 0, 0)),
            )
            .build()

        val frame = AseDecoder.decode(bytes).frames.single()

        assertContentEquals(intArrayOf(red, blue, blue, blue), frame.pixels)
    }

    @Test
    fun `a linked cel repeats the cel it points at`() {
        val bytes = AseFileBuilder()
            .frame(layer("body"), rgbaCel(0, 2, 2, IntArray(4) { red }))
            .frame(linkedCel(0, toFrame = 0))
            .build()

        val frames = AseDecoder.decode(bytes).frames

        assertEquals(2, frames.size)
        assertContentEquals(frames[0].pixels, frames[1].pixels)
    }

    @Test
    fun `reads tags`() {
        val bytes = AseFileBuilder()
            .frame(layer("body"), tags("walk_north" to 0..1, "idle_south" to 2..2))
            .frame()
            .frame()
            .build()

        val tags = AseDecoder.decode(bytes).tags

        assertEquals(listOf(AseTag("walk_north", 0, 1), AseTag("idle_south", 2, 2)), tags)
    }

    @Test
    fun `rejects a tilemap layer by name`() {
        val bytes = AseFileBuilder().frame(layer("tiles", type = 2)).build()

        val failure = assertFailsWith<AseFormatException> { AseDecoder.decode(bytes) }

        assertTrue("tilemap" in failure.message.orEmpty(), failure.message)
    }

    @Test
    fun `rejects a file that is not Aseprite`() {
        assertFailsWith<AseFormatException> { AseDecoder.decode(ByteArray(200)) }
    }

    @Test
    fun `rejects a truncated file`() {
        val bytes = AseFileBuilder().frame(layer("body"), rgbaCel(0, 2, 2, IntArray(4))).build()

        assertFailsWith<AseFormatException> { AseDecoder.decode(bytes.copyOf(bytes.size - 10)) }
    }
}
