package com.faultory.core.i18n

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
data class LocaleDefinition(
    /** A canonical language tag. It names the files of the language. */
    val tag: String,
    val displayName: String
)

/** The languages of the game (`i18n/locales.json`), in the order the language setting cycles them. */
@Serializable
data class LocaleList(
    /** The tag of the language that fills the gaps of the others. */
    val fallback: String = "",
    val languages: List<LocaleDefinition> = emptyList()
) {
    fun locales(): List<Locale> = languages.map { Locale.forLanguageTag(it.tag) }

    fun requireUsable() {
        val tags = languages.map { it.tag }
        val malformed = tags.filterNot(::isLanguageTag)
        require(malformed.isEmpty()) { "Malformed language tags: ${malformed.joinToString()}" }
        require(tags.distinct().size == tags.size) { "Language tags must be unique" }
        require(fallback in tags) { "The fallback '$fallback' is not one of the languages" }
    }
}

/** Whether [tag] is written the way Java writes it, such as `ru` or `en-US`. */
fun isLanguageTag(tag: String): Boolean =
    tag != UNDETERMINED_TAG && Locale.forLanguageTag(tag).toLanguageTag() == tag

private const val UNDETERMINED_TAG = "und"
