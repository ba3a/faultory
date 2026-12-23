package com.faultory.editor.ui.tree

import com.faultory.editor.model.MapElementKind
import com.faultory.editor.model.SceneryKind

sealed class AssetSelection {
    data class Product(val id: String) : AssetSelection()
    data class Worker(val id: String) : AssetSelection()
    data class Machine(val id: String) : AssetSelection()
    data class Level(val id: String) : AssetSelection()
    data class Blueprint(val shopAssetPath: String) : AssetSelection()

    /** An entry of one of the scenery catalogs - a terrain, ground tile, wall piece or style. */
    data class Scenery(val kind: SceneryKind, val id: String) : AssetSelection()

    data class Encounter(val id: String) : AssetSelection()
    data class NamedCondition(val id: String) : AssetSelection()

    data class Hint(val id: String) : AssetSelection()

    /** The timing that all tutorial hints share. */
    data object TutorialRoot : AssetSelection()

    /** The interface texts whose keys start with [group]. */
    data class InterfaceTexts(val group: String) : AssetSelection()

    /** The factory map itself: its grounds, camera, scenery and seed. */
    data object MapRoot : AssetSelection()

    /** An entry of one of the factory map's lists. */
    data class MapElement(val kind: MapElementKind, val id: String) : AssetSelection()
}
