package com.faultory.editor.model

import com.faultory.core.content.LevelCatalog
import com.faultory.core.content.SceneryStyleCatalog
import com.faultory.core.content.ShopCatalog
import com.faultory.core.content.TerrainCatalog
import com.faultory.core.content.TileCatalog
import com.faultory.core.content.WallCatalog
import com.faultory.core.scenery.SceneryContent
import com.faultory.core.shop.ShopBlueprint
import com.faultory.editor.i18n.Translations

/**
 * All the data an editor session can edit, as one immutable value. An edit makes a new document that
 * shares every unchanged part with the old one, which is what makes the undo history cheap.
 */
data class EditorDocument(
    val shopCatalog: ShopCatalog,
    val levelCatalog: LevelCatalog,
    /** Keyed by `shopAssetPath`. */
    val blueprints: Map<String, ShopBlueprint> = emptyMap(),
    val terrainCatalog: TerrainCatalog = TerrainCatalog(),
    val tileCatalog: TileCatalog = TileCatalog(),
    val wallCatalog: WallCatalog = WallCatalog(),
    val sceneryStyleCatalog: SceneryStyleCatalog = SceneryStyleCatalog(),
    val translations: Translations = Translations(),
) {
    /** The scenery catalogs as the game reads them, for laying out a blueprint's scenery. */
    fun sceneryContent(): SceneryContent = SceneryContent(terrainCatalog, tileCatalog, wallCatalog, sceneryStyleCatalog)
}

/** The outcome of an operation on a document: its [result], and the [document] it leaves behind. */
data class DocumentEdit<R>(val result: R, val document: EditorDocument)
