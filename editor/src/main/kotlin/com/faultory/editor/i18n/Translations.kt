package com.faultory.editor.i18n

import com.faultory.core.i18n.MessageKey
import com.faultory.core.i18n.SupportedLocale
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.util.Locale

/** The texts of every catalog entry, one bundle per translation file, as an immutable value. */
@Serializable(with = TranslationsSerializer::class)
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
}

/** Nested as category, id, locale, field: the parts of a translation file's path, then its content. */
object TranslationsSerializer : KSerializer<Translations> {
    private val texts = MapSerializer(String.serializer(), String.serializer())
    private val byLocale = MapSerializer(String.serializer(), texts)
    private val byId = MapSerializer(String.serializer(), byLocale)
    private val byCategory = MapSerializer(String.serializer(), byId)

    override val descriptor: SerialDescriptor =
        SerialDescriptor("com.faultory.editor.i18n.Translations", byCategory.descriptor)

    override fun serialize(encoder: Encoder, value: Translations) {
        val nested = linkedMapOf<String, MutableMap<String, MutableMap<String, Map<String, String>>>>()
        value.bundles.forEach { (coord, bundle) ->
            nested.getOrPut(coord.category, ::linkedMapOf).getOrPut(coord.id, ::linkedMapOf)[coord.localeTag] = bundle
        }
        encoder.encodeSerializableValue(byCategory, nested)
    }

    override fun deserialize(decoder: Decoder): Translations {
        val bundles = linkedMapOf<Translations.Coord, Map<String, String>>()
        decoder.decodeSerializableValue(byCategory).forEach { (category, ids) ->
            ids.forEach { (id, locales) ->
                locales.forEach { (tag, bundle) ->
                    bundles[Translations.Coord(category, id, Locale.forLanguageTag(tag))] = bundle
                }
            }
        }
        return Translations(bundles)
    }
}
