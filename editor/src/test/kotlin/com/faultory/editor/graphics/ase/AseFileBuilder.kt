package com.faultory.editor.graphics.ase

import java.io.ByteArrayOutputStream
import java.util.zip.Deflater

/**
 * Hand-assembles `.ase` files chunk by chunk, following Aseprite's `docs/ase-file-specs.md`, so
 * decoder tests can build exactly the shape they exercise. Adapted from roto's test builder.
 */
internal class AseFileBuilder(
    private val width: Int = 2,
    private val height: Int = 2,
    private val colorDepth: Int = 32,
    private val flags: Int = 1,
    private val transparentIndex: Int = 0,
) {
    private val frames = mutableListOf<ByteArray>()

    fun frame(vararg chunks: ByteArray, durationMs: Int = 100): AseFileBuilder {
        frames += Out().apply {
            dword(16 + chunks.sumOf { it.size })
            word(0xF1FA)
            word(chunks.size)
            word(durationMs)
            zeros(2)
            dword(chunks.size)
            chunks.forEach(::bytes)
        }.toByteArray()
        return this
    }

    fun build(): ByteArray = Out().apply {
        dword(128 + frames.sumOf { it.size })
        word(0xA5E0)
        word(frames.size)
        word(width)
        word(height)
        word(colorDepth)
        dword(flags)
        word(100)
        dword(0)
        dword(0)
        byte(transparentIndex)
        zeros(3)
        word(0)
        byte(1)
        byte(1)
        zeros(92)
        frames.forEach(::bytes)
    }.toByteArray()

    class Out {
        private val stream = ByteArrayOutputStream()
        fun byte(value: Int) = stream.write(value and 0xFF)
        fun word(value: Int) {
            byte(value)
            byte(value ushr 8)
        }
        fun short(value: Int) = word(value)
        fun dword(value: Int) {
            word(value)
            word(value ushr 16)
        }
        fun zeros(count: Int) = repeat(count) { byte(0) }
        fun bytes(data: ByteArray) = stream.write(data)
        fun string(value: String) {
            val data = value.toByteArray(Charsets.UTF_8)
            word(data.size)
            bytes(data)
        }
        fun toByteArray(): ByteArray = stream.toByteArray()
    }

    companion object {
        const val LAYER_VISIBLE = 1
        const val LAYER_BACKGROUND = 8
        const val LAYER_REFERENCE = 64

        fun chunk(type: Int, body: Out.() -> Unit): ByteArray {
            val data = Out().apply(body).toByteArray()
            return Out().apply {
                dword(6 + data.size)
                word(type)
                bytes(data)
            }.toByteArray()
        }

        fun palette(colours: List<Int>): ByteArray = chunk(0x2019) {
            dword(colours.size)
            dword(0)
            dword(colours.size - 1)
            zeros(8)
            colours.forEach { argb ->
                word(0)
                byte(argb ushr 16)
                byte(argb ushr 8)
                byte(argb)
                byte(argb ushr 24)
            }
        }

        fun tags(vararg tags: Pair<String, IntRange>): ByteArray = chunk(0x2018) {
            word(tags.size)
            zeros(8)
            tags.forEach { (name, range) ->
                word(range.first)
                word(range.last)
                byte(0)
                word(0)
                zeros(6)
                zeros(4)
                string(name)
            }
        }

        fun layer(
            name: String,
            flags: Int = LAYER_VISIBLE,
            type: Int = 0,
            childLevel: Int = 0,
            opacity: Int = 255,
        ): ByteArray = chunk(0x2004) {
            word(flags)
            word(type)
            word(childLevel)
            zeros(6)
            byte(opacity)
            zeros(3)
            string(name)
            if (type == 2) dword(0)
        }

        private fun Out.celHeader(layer: Int, x: Int, y: Int, opacity: Int, type: Int) {
            word(layer)
            short(x)
            short(y)
            byte(opacity)
            word(type)
            short(0)
            zeros(5)
        }

        /** A compressed RGBA cel; [argb] is row-major. */
        fun rgbaCel(layer: Int, width: Int, height: Int, argb: IntArray, x: Int = 0, y: Int = 0, opacity: Int = 255) =
            chunk(0x2005) {
                celHeader(layer, x, y, opacity, type = 2)
                word(width)
                word(height)
                val raw = Out().apply {
                    argb.forEach {
                        byte(it ushr 16)
                        byte(it ushr 8)
                        byte(it)
                        byte(it ushr 24)
                    }
                }.toByteArray()
                bytes(deflate(raw))
            }

        /** A raw (uncompressed) indexed cel. */
        fun indexedCel(layer: Int, width: Int, height: Int, indices: ByteArray) = chunk(0x2005) {
            celHeader(layer, 0, 0, 255, type = 0)
            word(width)
            word(height)
            bytes(indices)
        }

        fun linkedCel(layer: Int, toFrame: Int) = chunk(0x2005) {
            celHeader(layer, 0, 0, 255, type = 1)
            word(toFrame)
        }

        private fun deflate(bytes: ByteArray): ByteArray {
            val deflater = Deflater()
            deflater.setInput(bytes)
            deflater.finish()
            val buffer = ByteArray(bytes.size + 64)
            val size = deflater.deflate(buffer)
            deflater.end()
            return buffer.copyOf(size)
        }
    }
}
