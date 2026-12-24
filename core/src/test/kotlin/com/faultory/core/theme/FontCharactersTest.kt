package com.faultory.core.theme

import com.faultory.core.TestAssets
import com.faultory.core.assets.AssetPaths
import com.faultory.core.i18n.InterfaceTexts
import com.faultory.core.i18n.SupportedLocale
import com.faultory.core.i18n.gameTexts
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FontCharactersTest {
    private val shipped: (String) -> String? = { path ->
        TestAssets.root.resolve(path).takeIf { it.isRegularFile() }?.readText()
    }

    @AfterTest
    fun restoreLanguages() = SupportedLocale.load(shipped)

    @Test
    fun `the font has the defaults and then every other character of the texts once`() {
        assertEquals("abcж»", fontCharacters(listOf("cab\n", "ж»ж"), defaults = "abc"))
    }

    @Test
    fun `every character of every shipped text is found`() {
        SupportedLocale.load(shipped)

        val found = textCharacters(gameTexts(shipped, InterfaceTexts(shipped)))

        val inFiles = TestAssets.root.resolve("i18n").listDirectoryEntries()
            .filter { it.fileName.toString() != "locales.json" }
            .flatMap { it.listDirectoryEntries() }
            .flatMap { file -> VALUE.findAll(file.readText()).map { it.groupValues[1].replace("\\n", "") } }
        assertEquals(emptySet(), textCharacters(inFiles) - found - '\\')
    }

    @Test
    fun `a new language brings its characters without code`() {
        val files = mapOf(
            AssetPaths.locales to
                """{"fallback": "en-US", "languages": [{"tag": "en-US", "displayName": "E"},
                    {"tag": "el", "displayName": "G"}]}""",
            AssetPaths.interfaceTexts("en-US") to """{"a": "a"}""",
            AssetPaths.interfaceTexts("el") to """{"a": "α"}""",
            AssetPaths.levelCatalog to shipped(AssetPaths.levelCatalog)!!,
            "i18n/levels/wheel-works.el.json" to """{"displayName": "β"}""",
            AssetPaths.factoryMap to "{broken",
        )
        SupportedLocale.load(files::get)

        val found = textCharacters(gameTexts(files::get, InterfaceTexts(files::get)))

        assertTrue(found.containsAll(listOf('a', 'α', 'β')), "$found")
    }

    private companion object {
        /** The value of one `"key": "value"` line of a text file. */
        val VALUE = Regex("""":\s*"((?:[^"\\]|\\.)*)"""")
    }
}
