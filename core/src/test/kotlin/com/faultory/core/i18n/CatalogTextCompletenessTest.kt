package com.faultory.core.i18n

import com.faultory.core.TestAssets
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Every worker and machine has its item card text in every language. Reads the files themselves:
 * [CatalogTranslations] falls back to English and then to the id, so it cannot see a gap.
 */
class CatalogTextCompletenessTest {
    private val catalog = FileSystemContentSource(TestAssets.root).load().shopCatalog

    @Test
    fun `every worker and machine has a name, purpose and flavour in every language`() {
        val keys = mapOf(
            catalog.workers.map { it.id } to listOf(
                CatalogMessageKey.WORKER_DISPLAYNAME,
                CatalogMessageKey.WORKER_PURPOSE,
                CatalogMessageKey.WORKER_FLAVOUR
            ),
            catalog.machines.map { it.id } to listOf(
                CatalogMessageKey.MACHINE_DISPLAYNAME,
                CatalogMessageKey.MACHINE_PURPOSE,
                CatalogMessageKey.MACHINE_FLAVOUR
            )
        )

        val missing = keys.flatMap { (ids, fields) ->
            ids.flatMap { id ->
                SupportedLocale.all.flatMap { locale ->
                    fields.filter { textOf(it, id, locale.toLanguageTag()).isNullOrBlank() }
                        .map { "${it.category}/$id.${locale.toLanguageTag()}: ${it.field}" }
                }
            }
        }

        assertEquals(emptyList(), missing)
    }

    private fun textOf(key: CatalogMessageKey, id: String, localeTag: String): String? {
        val file = TestAssets.root.resolve("i18n/${key.category}/$id.$localeTag.json")
        if (!file.exists()) return null
        val bundle: JsonObject = FaultoryJson.instance.parseToJsonElement(file.readText()).jsonObject
        return bundle[key.field]?.jsonPrimitive?.contentOrNull
    }
}
