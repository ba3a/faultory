package com.faultory.core.i18n

import com.faultory.core.assets.AssetPaths
import com.faultory.core.assets.readRequiredAsset
import com.faultory.core.config.FaultoryJson
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.util.Locale

/**
 * The texts of the interface (`i18n/ui/<locale>.json`). The fallback file is read at once, and the
 * game cannot start without it. A gap or a broken file of another language shows the fallback text.
 */
class InterfaceTexts(private val resourceReader: (path: String) -> String?) {
    private val cache = HashMap<String, Map<String, String>>()
    private val loggedMissing = HashSet<Pair<String, UiMessageKey>>()

    init {
        textsOf(SupportedLocale.fallback)
    }

    fun invalidateCache() {
        cache.clear()
    }

    fun resolve(key: UiMessageKey, locale: Locale): String {
        val primary = textsOf(locale)[key.path]
        if (!primary.isNullOrEmpty()) return primary
        if (loggedMissing.add(locale.toLanguageTag() to key)) {
            System.err.println("[InterfaceTexts] No ${locale.toLanguageTag()} text for '${key.path}'")
        }
        return textsOf(SupportedLocale.fallback)[key.path]?.takeIf { it.isNotEmpty() } ?: key.path
    }

    /** Every text of every language. */
    fun all(): List<String> = SupportedLocale.all.flatMap { textsOf(it).values }

    private fun textsOf(locale: Locale): Map<String, String> = cache.getOrPut(locale.toLanguageTag()) {
        val path = AssetPaths.interfaceTexts(locale.toLanguageTag())
        if (locale == SupportedLocale.fallback) {
            readRequiredAsset(path, resourceReader, ::decode)
        } else {
            readOptional(path)
        }
    }

    private fun readOptional(path: String): Map<String, String> {
        val text = resourceReader(path) ?: return emptyMap()
        return try {
            decode(text)
        } catch (e: IllegalArgumentException) {
            System.err.println("[InterfaceTexts] Broken file '$path': ${e.message}")
            emptyMap()
        }
    }

    private fun decode(text: String): Map<String, String> = FaultoryJson.instance.decodeFromString(
        MapSerializer(String.serializer(), String.serializer()),
        text
    )
}
