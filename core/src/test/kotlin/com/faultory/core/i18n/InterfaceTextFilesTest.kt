package com.faultory.core.i18n

import com.faultory.core.TestAssets
import com.faultory.core.assets.AssetPaths
import com.faultory.core.config.FaultoryJson
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Reads the files themselves: [InterfaceTexts] falls back, so it cannot see a gap. */
class InterfaceTextFilesTest {

    @BeforeTest
    fun setUp() = useShippedLocales()

    @Test
    fun `the fallback language has its file and no file lacks a language`() {
        val languages = SupportedLocale.all.map { AssetPaths.interfaceTexts(it.toLanguageTag()) }.toSet()
        val files = TestAssets.root.resolve("i18n/ui").listDirectoryEntries().map { "i18n/ui/${it.name}" }.toSet()

        assertTrue(AssetPaths.interfaceTexts(SupportedLocale.fallback.toLanguageTag()) in files)
        assertEquals(emptySet(), files - languages)
    }

    @Test
    fun `every key has a fallback text`() {
        val texts = textsOf(SupportedLocale.fallback.toLanguageTag())

        assertEquals(emptyList(), UiMessageKey.entries.filter { texts[it.path].isNullOrEmpty() })
    }

    @Test
    fun `no file has an unknown key`() {
        val known = UiMessageKey.entries.map { it.path }.toSet()

        SupportedLocale.all.forEach { locale ->
            assertEquals(emptySet(), textsOf(locale.toLanguageTag()).keys - known, locale.toLanguageTag())
        }
    }

    @Test
    fun `the placeholders of every language agree with the fallback`() {
        val fallback = textsOf(SupportedLocale.fallback.toLanguageTag())

        SupportedLocale.all.forEach { locale ->
            val tag = locale.toLanguageTag()
            textsOf(tag).forEach { (key, text) ->
                assertEquals(messagePlaceholders(fallback.getValue(key)), messagePlaceholders(text), "$tag $key")
            }
        }
    }

    /** A language without a file has no texts of its own. */
    private fun textsOf(tag: String): Map<String, String> {
        val file = TestAssets.root.resolve(AssetPaths.interfaceTexts(tag))
        if (!file.exists()) return emptyMap()
        val serializer = MapSerializer(String.serializer(), String.serializer())
        return FaultoryJson.instance.decodeFromString(serializer, file.readText())
    }
}
