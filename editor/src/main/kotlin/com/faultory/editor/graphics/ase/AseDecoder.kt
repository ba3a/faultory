package com.faultory.editor.graphics.ase

import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/**
 * Decodes an Aseprite `.ase` / `.aseprite` file into one composited image per frame.
 *
 * Reads RGBA, grayscale and indexed sprites. Each frame is its visible layers drawn bottom to top
 * with layer and cel opacity; hidden layers, layers inside a hidden group and reference layers are
 * left out, the way Aseprite's own export leaves them out. Every blend mode composites as normal.
 * Tilemap layers are rejected with an [AseFormatException]; so is anything malformed.
 *
 * Field layout follows Aseprite's `docs/ase-file-specs.md`. Ported and extended from roto's
 * `com.roto.core.ase.AseReader` (Apache-2.0), which reads indexed sprites only.
 */
object AseDecoder {

    fun read(path: Path): AseAnimation = decode(Files.readAllBytes(path))

    fun decode(bytes: ByteArray): AseAnimation {
        val input = LittleEndianInput(bytes)
        val document = Document(readHeader(input, bytes.size))
        repeat(document.header.frameCount) { frameIndex -> readFrame(input, frameIndex, document) }
        for (tag in document.tags) {
            checkFormat(tag.to < document.frames.size) {
                "Tag '${tag.name}' ends at frame ${tag.to}, but there are ${document.frames.size} frames"
            }
        }
        return AseAnimation(document.header.width, document.header.height, document.frames, document.tags)
    }

    private class Header(
        val frameCount: Int,
        val width: Int,
        val height: Int,
        val colorDepth: Int,
        val flags: Int,
        val transparentIndex: Int,
    )

    private class Layer(val visible: Boolean, val opacity: Int, val background: Boolean)

    /**
     * A cel's pixels. [pixels] are ARGB, or palette indices when [indexed]: those resolve only when
     * the frame composites, because a palette chunk may follow the cels it colours.
     */
    private class CelImage(val width: Int, val height: Int, val pixels: IntArray, val indexed: Boolean)

    /** One layer's image in one frame, with its top-left corner at ([x], [y]) on the canvas. */
    private class Cel(val x: Int, val y: Int, val opacity: Int, val image: CelImage)

    private class Document(val header: Header) {
        val palette = IntArray(FULL_PALETTE)
        val layers = mutableListOf<Layer>()

        /** Effective visibility of the group open at each child level, for the layers nested in it. */
        val groupVisibility = mutableListOf<Boolean>()
        val cels = mutableListOf<Map<Int, Cel>>()
        val frames = mutableListOf<AseImage>()
        val tags = mutableListOf<AseTag>()
    }

    /** What one frame's chunks gather before the frame composites. */
    private class FrameChunks {
        val cels = linkedMapOf<Int, Cel>()
        var sawPalette = false
        val legacyPalettes = mutableListOf<Pair<LittleEndianInput, Boolean>>()
    }

    private fun readHeader(input: LittleEndianInput, actualSize: Int): Header {
        val header = input.sub(HEADER_SIZE)
        val fileSize = header.dword()
        checkFormat(header.word() == HEADER_MAGIC) { "Not an Aseprite file: bad header magic" }
        checkFormat(fileSize <= actualSize) { "File is truncated: $actualSize of $fileSize bytes" }
        val frameCount = header.word()
        val width = header.word()
        val height = header.word()
        val colorDepth = header.word()
        checkFormat(colorDepth in SUPPORTED_DEPTHS) { "Unknown colour depth: $colorDepth bits per pixel" }
        val flags = header.dword()
        // Deprecated speed, then two reserved DWORDs.
        header.skip(count = 10)
        val transparentIndex = header.byte()
        checkFormat(width > 0 && height > 0) { "Sprite has no pixels: ${width}x$height" }
        return Header(frameCount, width, height, colorDepth, flags, transparentIndex)
    }

    private fun readFrame(input: LittleEndianInput, frameIndex: Int, document: Document) {
        val frameSize = input.dword()
        checkFormat(input.word() == FRAME_MAGIC) { "Frame $frameIndex: bad frame magic" }
        val oldChunkCount = input.word()
        val durationMs = input.word()
        input.skip(count = 2)
        val newChunkCount = input.dword()
        val chunkCount = if (newChunkCount == 0) oldChunkCount else newChunkCount
        val body = input.sub(frameSize - FRAME_HEADER_SIZE)
        val chunks = FrameChunks()
        repeat(chunkCount) {
            val chunkSize = body.dword()
            val type = body.word()
            readChunk(type, body.sub(chunkSize - CHUNK_HEADER_SIZE), frameIndex, document, chunks)
        }
        // Aseprite writes the old palette chunk beside the new one for older readers; the new one
        // carries alpha, so the old one only counts in a file that has nothing else.
        if (!chunks.sawPalette) {
            chunks.legacyPalettes.forEach { (data, sixBit) -> readLegacyPalette(data, sixBit, document.palette) }
        }
        document.cels += chunks.cels
        document.frames += composite(document, chunks.cels, durationMs)
    }

    private fun readChunk(
        type: Int,
        data: LittleEndianInput,
        frameIndex: Int,
        document: Document,
        chunks: FrameChunks,
    ) {
        when (type) {
            CHUNK_PALETTE -> {
                readPalette(data, document.palette)
                chunks.sawPalette = true
            }
            CHUNK_OLD_PALETTE, CHUNK_OLD_PALETTE_64 ->
                chunks.legacyPalettes += data to (type == CHUNK_OLD_PALETTE_64)
            CHUNK_LAYER -> document.layers += readLayer(data, document)
            CHUNK_TAGS -> document.tags += readTags(data)
            CHUNK_CEL -> {
                val (layerIndex, cel) = readCel(data, frameIndex, document)
                if (cel != null) chunks.cels[layerIndex] = cel
            }
            // Colour profile, user data, cel extras, slices, tilesets: nothing a frame image shows.
            else -> Unit
        }
    }

    private fun readPalette(data: LittleEndianInput, palette: IntArray) {
        val size = data.dword()
        val first = data.dword()
        val last = data.dword()
        checkFormat(size in 1..FULL_PALETTE && first <= last && last < size) {
            "Palette chunk covers $first..$last of $size entries"
        }
        data.skip(PALETTE_RESERVED)
        for (index in first..last) {
            val flags = data.word()
            palette[index] = argb(red = data.byte(), green = data.byte(), blue = data.byte(), alpha = data.byte())
            if (flags and PALETTE_ENTRY_HAS_NAME != 0) data.string()
        }
    }

    /** The pre-1.1 palette chunks: packets of opaque RGB entries, each after a skip. */
    private fun readLegacyPalette(data: LittleEndianInput, sixBit: Boolean, palette: IntArray) {
        var next = 0
        repeat(data.word()) {
            next += data.byte()
            val count = data.byte().let { if (it == 0) FULL_PALETTE else it }
            checkFormat(next + count <= FULL_PALETTE) { "Old palette chunk overruns 256 entries" }
            repeat(count) {
                palette[next++] = argb(
                    red = legacyChannel(data.byte(), sixBit),
                    green = legacyChannel(data.byte(), sixBit),
                    blue = legacyChannel(data.byte(), sixBit),
                )
            }
        }
    }

    private fun legacyChannel(value: Int, sixBit: Boolean): Int =
        if (sixBit) divideRounded(value.coerceAtMost(OLD_PALETTE_64_MAX) * OPAQUE, OLD_PALETTE_64_MAX) else value

    private fun readTags(data: LittleEndianInput): List<AseTag> {
        val count = data.word()
        data.skip(TAGS_RESERVED)
        return List(count) {
            val from = data.word()
            val to = data.word()
            // Direction, repeat count, reserved bytes, then the tag colour: nothing an import uses.
            data.skip(TAG_SKIPPED)
            val name = data.string()
            checkFormat(to >= from) { "Tag '$name' has frame range $from..$to" }
            AseTag(name, from, to)
        }
    }

    private fun readLayer(data: LittleEndianInput, document: Document): Layer {
        val flags = data.word()
        val type = data.word()
        val childLevel = data.word()
        // Default width and height, then blend mode: every blend mode composites as normal.
        data.skip(count = 6)
        val opacity = data.byte()
        data.skip(LAYER_RESERVED)
        val name = data.string()
        checkFormat(type != LAYER_TYPE_TILEMAP) { "Layer '$name': tilemap layers are not supported" }

        val groups = document.groupVisibility
        while (groups.size > childLevel) groups.removeAt(groups.lastIndex)
        val parentVisible = groups.lastOrNull() ?: true
        val visible = parentVisible &&
            flags and LAYER_FLAG_VISIBLE != 0 &&
            flags and LAYER_FLAG_REFERENCE == 0
        if (type == LAYER_TYPE_GROUP) groups += visible

        val layerOpacityValid = document.header.flags and FLAG_LAYER_OPACITY_VALID != 0
        return Layer(
            visible = visible && type != LAYER_TYPE_GROUP,
            opacity = if (layerOpacityValid) opacity else OPAQUE,
            background = flags and LAYER_FLAG_BACKGROUND != 0,
        )
    }

    /** The cel's layer index and pixels; null pixels for a cel this reader skips. */
    private fun readCel(data: LittleEndianInput, frameIndex: Int, document: Document): Pair<Int, Cel?> {
        val layerIndex = data.word()
        val x = data.short()
        val y = data.short()
        val opacity = data.byte()
        val type = data.word()
        // Z-index (stacking is taken from layer order) and reserved bytes.
        data.skip(count = 2 + CEL_RESERVED)
        val cel = when (type) {
            CEL_TYPE_RAW_IMAGE, CEL_TYPE_COMPRESSED_IMAGE -> {
                val width = data.word()
                val height = data.word()
                val bytesPerPixel = document.header.colorDepth / BITS_PER_BYTE
                val size = width * height * bytesPerPixel
                val raw = if (type == CEL_TYPE_RAW_IMAGE) {
                    data.bytes(size)
                } else {
                    inflate(data.bytes(data.remaining), size)
                }
                val pixels = pixels(raw, document.header.colorDepth)
                Cel(x, y, opacity, CelImage(width, height, pixels, indexed = bytesPerPixel == 1))
            }
            CEL_TYPE_LINKED -> {
                val linkedFrame = data.word()
                checkFormat(linkedFrame < frameIndex) {
                    "Frame $frameIndex layer $layerIndex links forward to frame $linkedFrame"
                }
                document.cels[linkedFrame][layerIndex]
            }
            else -> throw AseFormatException("Frame $frameIndex layer $layerIndex: tilemap cels are not supported")
        }
        return layerIndex to cel
    }

    private fun pixels(raw: ByteArray, colorDepth: Int): IntArray {
        fun at(index: Int) = raw[index].toInt() and BYTE_MAX
        return when (colorDepth) {
            DEPTH_RGBA -> IntArray(raw.size / RGBA_BYTES) { pixel ->
                val base = pixel * RGBA_BYTES
                argb(red = at(base), green = at(base + 1), blue = at(base + 2), alpha = at(base + RGBA_ALPHA))
            }
            DEPTH_GRAYSCALE -> IntArray(raw.size / 2) { pixel ->
                val value = at(pixel * 2)
                argb(red = value, green = value, blue = value, alpha = at(pixel * 2 + 1))
            }
            else -> IntArray(raw.size) { at(it) }
        }
    }

    private fun composite(document: Document, cels: Map<Int, Cel>, durationMs: Int): AseImage {
        val width = document.header.width
        val out = IntArray(width * document.header.height)
        for ((layerIndex, cel) in cels.entries.sortedBy { it.key }) {
            val layer = document.layers.getOrNull(layerIndex)
            checkFormat(layer != null) { "Cel on layer $layerIndex, but there are ${document.layers.size} layers" }
            if (!layer!!.visible) continue
            val opacity = divideRounded(layer.opacity * cel.opacity, OPAQUE)
            paint(out, width, cel, opacity) { value ->
                when {
                    !cel.image.indexed -> value
                    value == document.header.transparentIndex && !layer.background -> TRANSPARENT
                    else -> document.palette[value]
                }
            }
        }
        return AseImage(width, document.header.height, out, durationMs)
    }

    private inline fun paint(out: IntArray, width: Int, cel: Cel, opacity: Int, colourOf: (Int) -> Int) {
        val height = out.size / width
        val image = cel.image
        for (cy in 0 until image.height) {
            val y = cel.y + cy
            if (y !in 0 until height) continue
            for (cx in 0 until image.width) {
                val x = cel.x + cx
                if (x !in 0 until width) continue
                val colour = colourOf(image.pixels[cy * image.width + cx])
                val alpha = divideRounded((colour ushr ALPHA_SHIFT) * opacity, OPAQUE)
                if (alpha > 0) out[y * width + x] = over(colour, alpha, out[y * width + x])
            }
        }
    }

    /** [top] at [alpha] over [bottom], straight alpha, integer arithmetic. */
    private fun over(top: Int, alpha: Int, bottom: Int): Int {
        val below = bottom ushr ALPHA_SHIFT
        if (alpha == OPAQUE || below == 0) return (top and RGB_MASK) or (alpha shl ALPHA_SHIFT)
        val belowWeight = divideRounded(below * (OPAQUE - alpha), OPAQUE)
        val outAlpha = alpha + belowWeight
        fun mix(shift: Int): Int {
            val t = (top shr shift) and BYTE_MAX
            val b = (bottom shr shift) and BYTE_MAX
            return (t * alpha + b * belowWeight + outAlpha / 2) / outAlpha
        }
        return argb(red = mix(RED_SHIFT), green = mix(GREEN_SHIFT), blue = mix(0), alpha = outAlpha)
    }

    private fun inflate(compressed: ByteArray, expectedSize: Int): ByteArray {
        val inflater = Inflater()
        try {
            inflater.setInput(compressed)
            val out = ByteArray(expectedSize)
            var filled = 0
            while (filled < expectedSize && !inflater.finished()) {
                val count = inflater.inflate(out, filled, expectedSize - filled)
                if (count == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                filled += count
            }
            checkFormat(filled == expectedSize) { "Cel data inflates to $filled of $expectedSize bytes" }
            return out
        } catch (e: DataFormatException) {
            throw AseFormatException("Cel data is not valid zlib: ${e.message}", e)
        } finally {
            inflater.end()
        }
    }

    private fun argb(red: Int, green: Int, blue: Int, alpha: Int = OPAQUE): Int =
        (alpha shl ALPHA_SHIFT) or (red shl RED_SHIFT) or (green shl GREEN_SHIFT) or blue

    private fun divideRounded(numerator: Int, denominator: Int): Int = (numerator + denominator / 2) / denominator

    private const val HEADER_SIZE = 128
    private const val HEADER_MAGIC = 0xA5E0
    private const val FRAME_HEADER_SIZE = 16
    private const val FRAME_MAGIC = 0xF1FA
    private const val CHUNK_HEADER_SIZE = 6

    private const val DEPTH_INDEXED = 8
    private const val DEPTH_GRAYSCALE = 16
    private const val DEPTH_RGBA = 32
    private val SUPPORTED_DEPTHS = setOf(DEPTH_INDEXED, DEPTH_GRAYSCALE, DEPTH_RGBA)
    private const val BITS_PER_BYTE = 8
    private const val RGBA_BYTES = 4
    private const val RGBA_ALPHA = 3

    /** Header flag: the opacity byte of each layer chunk is meaningful. */
    private const val FLAG_LAYER_OPACITY_VALID = 1

    private const val CHUNK_OLD_PALETTE = 0x0004

    /** The oldest palette chunk, with 6-bit channels `0..63`. */
    private const val CHUNK_OLD_PALETTE_64 = 0x0011
    private const val OLD_PALETTE_64_MAX = 63
    private const val CHUNK_LAYER = 0x2004
    private const val CHUNK_CEL = 0x2005
    private const val CHUNK_TAGS = 0x2018
    private const val CHUNK_PALETTE = 0x2019

    private const val TAGS_RESERVED = 8

    /** Direction (1), repeat (2), reserved (6), RGB colour (3) and its extra byte (1). */
    private const val TAG_SKIPPED = 13

    private const val LAYER_FLAG_VISIBLE = 1
    private const val LAYER_FLAG_BACKGROUND = 8
    private const val LAYER_FLAG_REFERENCE = 64
    private const val LAYER_TYPE_GROUP = 1
    private const val LAYER_TYPE_TILEMAP = 2
    private const val LAYER_RESERVED = 3

    private const val CEL_TYPE_RAW_IMAGE = 0
    private const val CEL_TYPE_LINKED = 1
    private const val CEL_TYPE_COMPRESSED_IMAGE = 2
    private const val CEL_RESERVED = 5

    private const val PALETTE_RESERVED = 8
    private const val PALETTE_ENTRY_HAS_NAME = 1
    private const val FULL_PALETTE = 256

    private const val OPAQUE = 255
    private const val BYTE_MAX = 0xFF
    private const val TRANSPARENT = 0
    private const val RGB_MASK = 0xFFFFFF
    private const val ALPHA_SHIFT = 24
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8
}
