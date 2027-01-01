package com.faultory.editor.ui.tree

import com.faultory.editor.model.MapElementKind
import com.faultory.editor.model.SceneryKind

/** [typeName] is what the author calls this kind of asset; [name] is null for the only one of its kind. */
sealed class AssetSelection(val typeName: String, val name: String?) {
    /** An entry of the shop catalog. */
    sealed class ShopCatalogEntry(typeName: String, id: String) : AssetSelection(typeName, id)

    data class Product(val id: String) : ShopCatalogEntry("product", id)
    data class Worker(val id: String) : ShopCatalogEntry("worker", id)
    data class Machine(val id: String) : ShopCatalogEntry("machine", id)
    data class Costume(val id: String) : ShopCatalogEntry("costume", id)
    data class Visitor(val id: String) : AssetSelection("visitor", id)
    data class Level(val id: String) : AssetSelection("level", id)
    data class Blueprint(val shopAssetPath: String) : AssetSelection("blueprint", shopAssetPath)

    /** An entry of one of the scenery catalogs - a terrain, ground tile, wall piece or style. */
    data class Scenery(val kind: SceneryKind, val id: String) : AssetSelection(kind.label, id)

    data class Encounter(val id: String) : AssetSelection("encounter", id)
    data class NamedCondition(val id: String) : AssetSelection("named condition", id)

    data class Hint(val id: String) : AssetSelection("hint", id)

    /** The timing that all tutorial hints share. */
    data object TutorialRoot : AssetSelection("tutorial", null)

    data class Interaction(val id: String) : AssetSelection("interaction", id)

    /** The group of the interactions, which shows what the catalog as a whole lacks. */
    data object InteractionsRoot : AssetSelection("interactions", null)

    /** The interface texts whose keys start with [group]. */
    data class InterfaceTexts(val group: String) : AssetSelection("interface texts", group)

    /** The colours and the font of the interface. */
    data object InterfaceTheme : AssetSelection("interface theme", null)

    /** Every sound of the game, and what makes it. */
    data object Sounds : AssetSelection("sounds", null)

    /** Every effect of the shop floor, and the events that start them. */
    data object Effects : AssetSelection("effects", null)

    /** The factory map itself: its grounds, camera, scenery and seed. */
    data object MapRoot : AssetSelection("factory map", null)

    /** An entry of one of the factory map's lists. */
    data class MapElement(val kind: MapElementKind, val id: String) : AssetSelection(kind.label, id)
}
