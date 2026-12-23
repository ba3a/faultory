package com.faultory.editor.i18n

import com.faultory.core.i18n.MessageKey
import com.faultory.core.i18n.SupportedLocale
import java.util.Locale

/** The texts of every catalog entry, one bundle per translation file, as an immutable value. */
data class Translations(val bundles: Map<Coord, Map<String, String>> = emptyMap()) {

    data class Coord(val category: String, val id: String, val locale: Locale) {
        val localeTag: String get() = locale.toLanguageTag()
    }

    fun value(messageKey: MessageKey, category: String, id: String, locale: Locale): String =
        bundles[Coord(category, id, locale)]?.get(TranslationStore.leafField(messageKey)).orEmpty()

    /** An empty [value] removes the text; a bundle left without texts goes with its file. */
    fun withValue(messageKey: MessageKey, category: String, id: String, locale: Locale, value: String): Translations {
        if (value(messageKey, category, id, locale) == value) return this
        val coord = Coord(category, id, locale)
        val field = TranslationStore.leafField(messageKey)
        val old = bundles[coord].orEmpty()
        val bundle = if (value.isEmpty()) old - field else old + (field to value)
        return Translations(if (bundle.isEmpty()) bundles - coord else bundles + (coord to bundle))
    }

    fun renameId(category: String, oldId: String, newId: String): Translations {
        if (oldId == newId) return this
        val renamed = bundles.toMutableMap()
        SupportedLocale.all.forEach { locale ->
            val bundle = renamed.remove(Coord(category, oldId, locale)) ?: return@forEach
            renamed[Coord(category, newId, locale)] = bundle
        }
        return Translations(renamed)
    }

    fun deleteId(category: String, id: String): Translations =
        Translations(bundles.filterKeys { it.category != category || it.id != id })

    /** These texts with [other]'s bundles added, [other] winning where both have one. */
    operator fun plus(other: Translations): Translations = Translations(bundles + other.bundles)
}
