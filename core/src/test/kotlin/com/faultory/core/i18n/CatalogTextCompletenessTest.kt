package com.faultory.core.i18n

import com.faultory.core.TestAssets
import com.faultory.core.assets.AssetPaths
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.factorymap.FactoryMap
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Every worker and machine has its item card text in the fallback language, every level its map card
 * text, and every `textId` on the factory map its text. Another language may have gaps, which show
 * the fallback text. Reads the files themselves: [CatalogTranslations] falls back to the id, so it
 * cannot see a gap.
 */
class CatalogTextCompletenessTest {
    private val content = FileSystemContentSource(TestAssets.root).load()
    private val catalog = content.shopCatalog

    @BeforeTest
    fun setUp() = useShippedLocales()

    @Test
    fun `every worker and machine has a name, purpose and flavour in the fallback language`() {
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

        assertEquals(emptyList(), missingTexts(keys))
    }

    @Test
    fun `every level has a name, subtitle and description in the fallback language`() {
        val fields = listOf(
            CatalogMessageKey.LEVEL_DISPLAYNAME,
            CatalogMessageKey.LEVEL_SUBTITLE,
            CatalogMessageKey.LEVEL_DESCRIPTION
        )

        assertEquals(emptyList(), missingTexts(mapOf(content.levelCatalog.levels.map { it.id } to fields)))
    }

    @Test
    fun `every factory map text exists in the fallback language`() {
        val map = FaultoryJson.instance.decodeFromString(
            FactoryMap.serializer(),
            TestAssets.root.resolve(AssetPaths.factoryMap).readText()
        )
        val textIds = map.routes.mapNotNull { it.textId } + map.props.mapNotNull { it.textId }

        assertEquals(emptyList(), missingTexts(mapOf(textIds to listOf(CatalogMessageKey.MAP_TEXT))))
    }

    private fun missingTexts(keys: Map<List<String>, List<CatalogMessageKey>>): List<String> {
        val tag = SupportedLocale.fallback.toLanguageTag()
        return keys.flatMap { (ids, fields) ->
            ids.flatMap { id ->
                fields.filter { textOf(it, id, tag).isNullOrBlank() }.map { "${it.category}/$id.$tag: ${it.field}" }
            }
        }
    }

    private fun textOf(key: CatalogMessageKey, id: String, localeTag: String): String? {
        val file = TestAssets.root.resolve("i18n/${key.category}/$id.$localeTag.json")
        if (!file.exists()) return null
        val bundle: JsonObject = FaultoryJson.instance.parseToJsonElement(file.readText()).jsonObject
        return bundle[key.field]?.jsonPrimitive?.contentOrNull
    }
}
