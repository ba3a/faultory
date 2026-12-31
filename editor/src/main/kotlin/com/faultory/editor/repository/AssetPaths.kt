package com.faultory.editor.repository

import com.faultory.core.assets.AssetPaths as CoreAssetPaths

object AssetPaths {
    const val shopCatalog = CoreAssetPaths.shopCatalog
    const val levelCatalog = CoreAssetPaths.levelCatalog
    const val interactionCatalog = CoreAssetPaths.interactionCatalog
    const val visitorCatalog = CoreAssetPaths.visitorCatalog
    const val terrainCatalog = CoreAssetPaths.terrainCatalog
    const val tileCatalog = CoreAssetPaths.tileCatalog
    const val wallCatalog = CoreAssetPaths.wallCatalog
    const val sceneryStyleCatalog = CoreAssetPaths.sceneryStyleCatalog
    const val factoryMap = CoreAssetPaths.factoryMap
    const val encounterCatalog = CoreAssetPaths.encounterCatalog
    const val conditionLibrary = CoreAssetPaths.conditionLibrary
    const val hintCatalog = CoreAssetPaths.hintCatalog
    const val soundCatalog = CoreAssetPaths.soundCatalog
    const val effectCatalog = CoreAssetPaths.effectCatalog
    const val uiTheme = CoreAssetPaths.uiTheme
    const val locales = CoreAssetPaths.locales
    const val shopsDir = "shops"
    const val blueprintExtension = "json"

    fun blueprint(id: String): String = "$shopsDir/$id.$blueprintExtension"

    fun interfaceTexts(localeTag: String): String = CoreAssetPaths.interfaceTexts(localeTag)
}
