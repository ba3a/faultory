package com.faultory.core.assets

object AssetPaths {
    const val levelCatalog = "content/levels.json"
    const val shopCatalog = "content/shop-catalog.json"
    const val encounterCatalog = "content/encounters.json"
    const val conditionLibrary = "content/conditions.json"
    const val interactionCatalog = "content/interactions.json"
    const val visitorCatalog = "content/visitors.json"
    const val terrainCatalog = "content/terrains.json"
    const val tileCatalog = "content/tiles.json"
    const val wallCatalog = "content/walls.json"
    const val sceneryStyleCatalog = "content/scenery-styles.json"
    const val hintCatalog = "content/hints.json"
    const val factoryMap = "content/factory-map.json"
    const val soundCatalog = "content/sounds.json"
    const val effectCatalog = "content/effects.json"
    const val uiTheme = "content/ui-theme.json"
    const val locales = "i18n/locales.json"
    const val skinsDir = "skins/"
    const val defaultBeltSkin = "belt_default"

    fun interfaceTexts(localeTag: String): String = "i18n/ui/$localeTag.json"

    fun skinPath(id: String): String = "${skinsDir}$id.json"
}
