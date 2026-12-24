package com.faultory.core.i18n

import com.faultory.core.assets.AssetPaths
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.LevelCatalog
import com.faultory.core.content.ShopCatalog
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.tutorial.HintCatalog
import kotlinx.serialization.KSerializer

/**
 * Every text the game can show, in all languages. A packaged jar cannot list a folder, so the ids
 * of the catalog texts come from the content catalogs. A missing or broken file adds nothing here:
 * whoever loads it for its content reports it.
 */
fun gameTexts(resourceReader: (path: String) -> String?, interfaceTexts: InterfaceTexts): List<String> {
    val translations = CatalogTranslations(resourceReader)
    return interfaceTexts.all() + catalogTextIds(resourceReader).flatMap { (key, ids) ->
        ids.flatMap { id -> SupportedLocale.all.flatMap { translations.all(key.category, id, it) } }
    }
}

/** The ids that have catalog texts, under one key of each category. */
private fun catalogTextIds(resourceReader: (path: String) -> String?): Map<CatalogMessageKey, List<String>> {
    fun <T> read(path: String, serializer: KSerializer<T>): T? = resourceReader(path)?.let { text ->
        runCatching { FaultoryJson.instance.decodeFromString(serializer, text) }.getOrNull()
    }

    val shop = read(AssetPaths.shopCatalog, ShopCatalog.serializer())
    val levels = read(AssetPaths.levelCatalog, LevelCatalog.serializer())
    val hints = read(AssetPaths.hintCatalog, HintCatalog.serializer())
    val map = read(AssetPaths.factoryMap, FactoryMap.serializer())
    return mapOf(
        CatalogMessageKey.LEVEL_DISPLAYNAME to levels?.levels.orEmpty().map { it.id },
        CatalogMessageKey.WORKER_DISPLAYNAME to shop?.workers.orEmpty().map { it.id },
        CatalogMessageKey.MACHINE_DISPLAYNAME to shop?.machines.orEmpty().map { it.id },
        CatalogMessageKey.PRODUCT_DISPLAYNAME to shop?.products.orEmpty().map { it.id },
        CatalogMessageKey.HINT_TEXT to hints?.hints.orEmpty().map { it.id },
        CatalogMessageKey.MAP_TEXT to
            map?.let { it.routes.mapNotNull { route -> route.textId } + it.props.mapNotNull { prop -> prop.textId } }
                .orEmpty()
    )
}
