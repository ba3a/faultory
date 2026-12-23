package com.faultory.core.tutorial

import com.faultory.core.TestAssets
import com.faultory.core.assets.AssetPaths
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.i18n.SupportedLocale
import com.faultory.core.i18n.useShippedLocales
import kotlinx.serialization.SerializationException
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class HintCatalogAssetTest {
    private val catalog = shippedHints()

    @Test
    fun `the shipped catalog holds twelve hints on shipped levels`() {
        val levelIds = FileSystemContentSource(TestAssets.root).load().levelCatalog.levels.map { it.id }

        assertEquals(12, catalog.hints.size)
        catalog.hints.forEach { assertTrue(it.levels.isNotEmpty() && levelIds.containsAll(it.levels), it.id) }
    }

    @Test
    fun `every hint has a line of at most eight words in every language`() {
        useShippedLocales()
        SupportedLocale.all.forEach { locale ->
            val tag = locale.toLanguageTag()
            val texts = textsOf(tag)
            catalog.hints.forEach { hint ->
                val line = assertNotNull(texts[hint.textKey], "$tag lacks ${hint.textKey}")
                val words = line.split(' ').count { word -> word.any(Char::isLetter) }
                assertTrue(words in 1..8, "$tag ${hint.textKey} has $words words")
            }
        }
    }

    @Test
    fun `an unknown situation, target, gesture or skill does not load`() {
        val known = """{"hints":[{"id":"a","skill":"ADD_QA","levels":[],"situation":"CARD_SELECTED",
            "target":"UNIT","gesture":"NONE","priority":1,"textKey":"hint.upgrade"}]}"""
        FaultoryJson.instance.decodeFromString<HintCatalog>(known)

        listOf("ADD_QA", "CARD_SELECTED", "UNIT", "NONE").forEach { value ->
            assertFailsWith<SerializationException>(value) {
                FaultoryJson.instance.decodeFromString<HintCatalog>(known.replace("\"$value\"", "\"NOPE\""))
            }
        }
    }

    /** The file itself: [com.faultory.core.i18n.InterfaceTexts] would fall back for a missing line. */
    private fun textsOf(tag: String): Map<String, String> = FaultoryJson.instance.decodeFromString(
        TestAssets.root.resolve(AssetPaths.interfaceTexts(tag)).readText()
    )
}

internal fun shippedHints(): HintCatalog =
    FaultoryJson.instance.decodeFromString(TestAssets.root.resolve(AssetPaths.hintCatalog).readText())
