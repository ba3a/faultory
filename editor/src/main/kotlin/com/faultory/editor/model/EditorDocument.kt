package com.faultory.editor.model

import com.faultory.core.audio.SoundCatalog
import com.faultory.core.effects.EffectCatalog
import com.faultory.core.content.LevelCatalog
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.EncounterCatalog
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.graphics.InteractionCatalog
import com.faultory.core.i18n.LocaleList
import com.faultory.core.content.SceneryStyleCatalog
import com.faultory.core.content.ShopCatalog
import com.faultory.core.content.TerrainCatalog
import com.faultory.core.content.TileCatalog
import com.faultory.core.content.VisitorCatalog
import com.faultory.core.content.WallCatalog
import com.faultory.core.scenery.SceneryContent
import com.faultory.core.shop.CameraFraming
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.TileRect
import com.faultory.core.theme.UiTheme
import com.faultory.core.tutorial.HintCatalog
import com.faultory.editor.i18n.Translations
import com.faultory.editor.theme.drawableScenery
import kotlinx.serialization.Serializable

/**
 * All the data an editor session can edit, as one immutable value. An edit makes a new document that
 * shares every unchanged part with the old one, which is what makes the undo history cheap.
 * A backup is this value serialized, so a new part of it is backed up without further work.
 */
@Serializable
data class EditorDocument(
    val shopCatalog: ShopCatalog,
    val levelCatalog: LevelCatalog,
    val locales: LocaleList,
    /** The interface texts of each language, by language tag and then by key. */
    val interfaceTexts: Map<String, Map<String, String>>,
    /** Keyed by `shopAssetPath`. */
    val blueprints: Map<String, ShopBlueprint> = emptyMap(),
    val terrainCatalog: TerrainCatalog = TerrainCatalog(),
    val tileCatalog: TileCatalog = TileCatalog(),
    val wallCatalog: WallCatalog = WallCatalog(),
    val sceneryStyleCatalog: SceneryStyleCatalog = SceneryStyleCatalog(),
    val translations: Translations = Translations(),
    val factoryMap: FactoryMap = emptyFactoryMap(),
    val encounterCatalog: EncounterCatalog = EncounterCatalog(),
    val conditionLibrary: ConditionLibrary = ConditionLibrary(),
    val hintCatalog: HintCatalog = HintCatalog(),
    val interactionCatalog: InteractionCatalog = InteractionCatalog(),
    val soundCatalog: SoundCatalog = SoundCatalog(),
    val effectCatalog: EffectCatalog = EffectCatalog(),
    val visitorCatalog: VisitorCatalog = VisitorCatalog(),
    val uiTheme: UiTheme = UiTheme(),
) {
    /** The scenery catalogs as the game reads them, for laying out a blueprint's scenery. */
    fun sceneryContent(): SceneryContent = SceneryContent(
        terrainCatalog,
        tileCatalog,
        wallCatalog,
        sceneryStyleCatalog,
        uiTheme.drawableScenery()
    )
}

/** The map of a project that has none yet: bare grounds with room for the camera around them. */
private fun emptyFactoryMap(): FactoryMap {
    val grounds = TileRect(0, 0, GROUNDS_WIDTH, GROUNDS_HEIGHT)
    return FactoryMap(
        grounds = grounds,
        camera = CameraFraming(rest = grounds, limit = grounds.expandedBy(CAMERA_MARGIN)),
    )
}

private const val GROUNDS_WIDTH = 60
private const val GROUNDS_HEIGHT = 34
private const val CAMERA_MARGIN = 8

/** The outcome of an operation on a document: its [result], and the [document] it leaves behind. */
data class DocumentEdit<R>(val result: R, val document: EditorDocument)
