package com.faultory.core.scenery

import com.faultory.core.content.SceneryStyleCatalog
import com.faultory.core.content.TerrainCatalog
import com.faultory.core.content.TileCatalog
import com.faultory.core.content.WallCatalog
import com.faultory.core.theme.UiTheme

/**
 * The four catalogs scenery is laid out from, and the theme's colours for what they lack,
 * travelling together.
 */
data class SceneryContent(
    val terrains: TerrainCatalog = TerrainCatalog(),
    val tiles: TileCatalog = TileCatalog(),
    val walls: WallCatalog = WallCatalog(),
    val styles: SceneryStyleCatalog = SceneryStyleCatalog(),
    val colors: UiTheme.Scenery = UiTheme.Scenery()
)
