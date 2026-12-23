package com.faultory.core.i18n

import com.faultory.core.assets.AssetPaths
import com.faultory.core.assets.readRequiredAsset
import com.faultory.core.config.FaultoryJson
import java.util.Locale

/** The languages of the game. [load] must run before anything else is asked. */
object SupportedLocale {
    private var list: LocaleList? = null

    val fallback: Locale get() = Locale.forLanguageTag(loaded().fallback)

    val all: List<Locale> get() = loaded().locales()

    fun load(resourceReader: (path: String) -> String?) {
        list = readRequiredAsset(AssetPaths.locales, resourceReader) { text ->
            FaultoryJson.instance.decodeFromString<LocaleList>(text).also(LocaleList::requireUsable)
        }
    }

    fun resolve(tag: String?): Locale {
        if (tag.isNullOrBlank()) return fallback
        val parsed = Locale.forLanguageTag(tag)
        return all.firstOrNull { it.toLanguageTag().equals(parsed.toLanguageTag(), ignoreCase = true) }
            ?: fallback
    }

    fun next(current: Locale): Locale {
        val index = all.indexOfFirst { it.toLanguageTag() == current.toLanguageTag() }
        return all[((index.coerceAtLeast(0)) + 1) % all.size]
    }

    private fun loaded(): LocaleList = list ?: error("SupportedLocale.load must be called first")
}
