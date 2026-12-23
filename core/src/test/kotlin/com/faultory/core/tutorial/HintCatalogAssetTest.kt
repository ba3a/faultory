package com.faultory.core.tutorial

import com.faultory.core.TestAssets
import com.faultory.core.assets.AssetPaths
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.i18n.SupportedLocale
import kotlinx.serialization.SerializationException
import java.util.Properties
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
        SupportedLocale.all.forEach { locale ->
            val tag = locale.toLanguageTag()
            val bundle = bundleFile(if (tag == SupportedLocale.fallback.toLanguageTag()) "" else "_${locale.language}")
            catalog.hints.forEach { hint ->
                val line = assertNotNull(bundle.getProperty(hint.textKey), "$tag lacks ${hint.textKey}")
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

    /** The file itself: a `ResourceBundle` would fall back to English for a missing line. */
    private fun bundleFile(suffix: String): Properties = Properties().apply {
        val path = "i18n/messages$suffix.properties"
        val stream = assertNotNull(HintCatalogAssetTest::class.java.classLoader.getResourceAsStream(path))
        stream.reader(Charsets.UTF_8).use(::load)
    }
}

internal fun shippedHints(): HintCatalog =
    FaultoryJson.instance.decodeFromString(TestAssets.root.resolve(AssetPaths.hintCatalog).readText())
