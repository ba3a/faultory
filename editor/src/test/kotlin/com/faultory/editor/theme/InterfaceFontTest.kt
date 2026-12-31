package com.faultory.editor.theme

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.g2d.PixmapPacker
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator
import com.badlogic.gdx.utils.GdxNativesLoader
import com.faultory.core.theme.UiTheme
import com.faultory.core.theme.interfaceFontParameter
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** It is here because only the editor's tests have the native font library. */
class InterfaceFontTest {
    @Test
    fun `no letter loses a thin part at the game's size`() {
        val glyphs = glyphsOf("inшщюо")

        assertTrue(glyphs.getValue('i').size > glyphs.getValue('n').size, "the dot of i")
        assertNotEquals(glyphs.getValue('ш'), glyphs.getValue('щ'), "the tail of щ")
        assertEquals(strokes(glyphs.getValue('о')) + 1, strokes(glyphs.getValue('ю')), "the right side of ю")
    }

    /** The most separate strokes that one row of [glyph] crosses. */
    private fun strokes(glyph: List<String>): Int =
        glyph.maxOf { row -> row.split(' ').count { it.isNotEmpty() } }

    private fun glyphsOf(characters: String): Map<Char, List<String>> {
        GdxNativesLoader.load()
        val font = UiTheme().font
        val generator = FreeTypeFontGenerator(FileHandle(File("../assets/${font.file}")))
        val packer = PixmapPacker(PAGE, PAGE, Pixmap.Format.RGBA8888, 1, false)
        try {
            val parameter = interfaceFontParameter(font.size, characters).also { it.packer = packer }
            val data = generator.generateData(parameter)
            val page = packer.pages.first().pixmap
            return characters.associateWith { character ->
                val glyph = data.getGlyph(character)
                (0 until glyph.height).map { y ->
                    (0 until glyph.width).joinToString("") { x ->
                        if (Color(page.getPixel(glyph.srcX + x, glyph.srcY + y)).a > 0f) "#" else " "
                    }
                }
            }
        } finally {
            packer.dispose()
            generator.dispose()
        }
    }

    private companion object {
        const val PAGE = 256
    }
}
