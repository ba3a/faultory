package com.faultory.core.tutorial

import com.badlogic.gdx.assets.AssetManager
import com.badlogic.gdx.files.FileHandle
import com.faultory.core.TestAssets
import com.faultory.core.assets.AssetPaths
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.i18n.SupportedLocale
import com.faultory.core.i18n.useShippedLocales
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import java.nio.file.Files
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class HintCatalogAssetTest {
    private val catalog = shippedHints()

    /** [HintEngineTest] names each shipped hint, so a hint that goes missing fails there. */
    @Test
    fun `each hint of the shipped catalog is on shipped levels`() {
        val levelIds = FileSystemContentSource(TestAssets.root).load().levelCatalog.levels.map { it.id }

        catalog.hints.forEach { assertTrue(it.levels.isNotEmpty() && levelIds.containsAll(it.levels), it.id) }
    }

    @Test
    fun `every hint has a fallback line, and no line has more than eight words`() {
        useShippedLocales()
        SupportedLocale.all.forEach { locale ->
            val tag = locale.toLanguageTag()
            catalog.hints.forEach { hint ->
                val line = textOf(hint.id, tag)
                if (locale == SupportedLocale.fallback) assertNotNull(line, "$tag lacks ${hint.id}")
                if (line == null) return@forEach
                val words = line.split(' ').count { word -> word.any(Char::isLetter) }
                assertTrue(words in 1..8, "$tag ${hint.id} has $words words")
            }
        }
    }

    @Test
    fun `an unknown situation, target, gesture or skill does not load`() {
        val known = """{"hints":[{"id":"a","skill":"ADD_QA","levels":[],"situation":"CARD_SELECTED",
            "target":"UNIT","gesture":"NONE","priority":1}]}"""
        FaultoryJson.instance.decodeFromString<HintCatalog>(known)

        listOf("ADD_QA", "CARD_SELECTED", "UNIT", "NONE").forEach { value ->
            assertFailsWith<SerializationException>(value) {
                FaultoryJson.instance.decodeFromString<HintCatalog>(known.replace("\"$value\"", "\"NOPE\""))
            }
        }
    }

    @Test
    fun `the shipped timing and required skills are written in the file`() {
        val text = TestAssets.root.resolve(AssetPaths.hintCatalog).readText()

        assertTrue("\"quietSeconds\": 8" in text && "\"stepSeconds\": 6" in text)
        assertEquals(
            mapOf("worker-menu" to HintSkill.ASSIGN_BY_DRAG),
            catalog.hints.mapNotNull { hint -> hint.requiredSkill?.let { hint.id to it } }.toMap()
        )
    }

    @Test
    fun `the game does not load a catalog that repeats a hint id`() {
        val file = Files.createTempFile("hints", ".json").toFile()
        try {
            val first = catalog.hints.first()
            file.writeText(FaultoryJson.instance.encodeToString(HintCatalog(listOf(first, first))))
            val loader = HintCatalogAssetLoader { FileHandle(file) }
            val handle = FileHandle(file)
            loader.loadAsync(AssetManager(), file.name, handle, null)

            val failure = assertFailsWith<IllegalStateException> {
                loader.loadSync(AssetManager(), file.name, handle, null)
            }
            assertTrue(first.id in failure.message.orEmpty())
        } finally {
            file.delete()
        }
    }

    /** The file itself: [com.faultory.core.i18n.CatalogTranslations] would fall back for a missing line. */
    private fun textOf(id: String, tag: String): String? {
        val file = TestAssets.root.resolve("i18n/hints/$id.$tag.json")
        if (!file.exists()) return null
        return FaultoryJson.instance.decodeFromString<Map<String, String>>(file.readText())["text"]
    }
}

internal fun shippedHints(): HintCatalog =
    FaultoryJson.instance.decodeFromString(TestAssets.root.resolve(AssetPaths.hintCatalog).readText())
