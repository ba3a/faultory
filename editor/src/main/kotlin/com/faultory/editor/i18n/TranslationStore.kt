package com.faultory.editor.i18n

import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.MessageKey
import com.faultory.editor.repository.EditorJson
import com.faultory.editor.util.AtomicJsonWriter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.io.path.isDirectory
import kotlin.io.path.name
import kotlin.io.path.readText

/** Reads and writes the `i18n/<category>/<id>.<locale>.json` files. */
class TranslationStore(private val rootPath: Path) {

    fun load(locales: List<Locale>): Translations {
        val bundles = linkedMapOf<Translations.Coord, Map<String, String>>()
        CatalogMessageKey.entries.map { it.category }.distinct().forEach { category ->
            val dir = rootPath.resolve("i18n/$category")
            if (!dir.isDirectory()) return@forEach
            val files = Files.list(dir).use { it.sorted().toList() }
            for (file in files) {
                val coord = coordOf(category, file.name, locales) ?: continue
                bundles[coord] = read(file)
            }
        }
        return Translations(bundles)
    }

    /**
     * Makes the files match [translations], given that they matched [previous]: a bundle that is gone
     * loses its file, and a changed or missing one is written.
     */
    fun write(translations: Translations, previous: Translations) {
        (previous.bundles.keys - translations.bundles.keys).forEach { Files.deleteIfExists(filePath(it)) }
        for ((coord, bundle) in translations.bundles) {
            val path = filePath(coord)
            if (previous.bundles[coord] == bundle && Files.exists(path)) continue
            Files.createDirectories(path.parent)
            val obj = JsonObject(bundle.mapValues { JsonPrimitive(it.value) })
            AtomicJsonWriter.write(path, EditorJson.instance.encodeToString(JsonObject.serializer(), obj))
        }
    }

    private fun coordOf(category: String, fileName: String, locales: List<Locale>): Translations.Coord? =
        locales.firstNotNullOfOrNull { locale ->
            val suffix = ".${locale.toLanguageTag()}.json"
            if (!fileName.endsWith(suffix)) return@firstNotNullOfOrNull null
            Translations.Coord(category, fileName.removeSuffix(suffix), locale)
        }

    private fun read(path: Path): Map<String, String> {
        val element = EditorJson.instance.parseToJsonElement(path.readText(Charsets.UTF_8))
        require(element is JsonObject) { "Translation file $path is not a JSON object" }
        val map = linkedMapOf<String, String>()
        for ((key, value) in element.entries) {
            map[key] = value.jsonPrimitive.contentOrNull ?: continue
        }
        return map
    }

    private fun filePath(coord: Translations.Coord): Path =
        rootPath.resolve("i18n/${coord.category}/${coord.id}.${coord.localeTag}.json")

    companion object {
        fun leafField(messageKey: MessageKey): String =
            messageKey.path.substringAfterLast('.')

        fun keysForCategory(category: String): List<MessageKey> {
            return CatalogMessageKey.entries.filter { it.category == category }
        }
    }
}
