package com.faultory.editor.ui.map

import com.faultory.core.factorymap.unplacedAreas
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.ui.canvas.PathHit
import com.faultory.editor.ui.tree.AssetSelection

/** What the pointer is on. */
sealed interface MapHit {
    data class Point(val selection: AssetSelection.MapElement, val index: Int) : MapHit

    /** The line of a belt or route, between its points. */
    data class Line(val selection: AssetSelection.MapElement) : MapHit

    data class Building(val selection: AssetSelection.MapElement, val area: TileRect) : MapHit

    data class Prop(val selection: AssetSelection.MapElement, val area: TileRect) : MapHit

    /** The stand-in of a level without a building. */
    data class Unplaced(val levelId: String, val area: TileRect) : MapHit
}

/** The points of every belt and route. */
fun EditorDocument.mapPaths(): Map<AssetSelection.MapElement, List<TileCoordinate>> =
    factoryMap.routes.associate { AssetSelection.MapElement(MapElementKind.ROUTE, it.id) to it.path } +
        factoryMap.belts.associate { AssetSelection.MapElement(MapElementKind.BELT, it.id) to it.checkpoints }

/** The topmost thing at [tile]; the path of [selected] comes before everything, so it stays editable. */
fun pick(document: EditorDocument, selected: AssetSelection?, tile: TileCoordinate): MapHit? {
    val paths = document.mapPaths()
    fun onPath(selection: AssetSelection.MapElement, points: List<TileCoordinate>): MapHit? =
        when (val hit = PathHit.of(points, tile)) {
            is PathHit.Point -> MapHit.Point(selection, hit.index)
            PathHit.Line -> MapHit.Line(selection)
            null -> null
        }
    val own = (selected as? AssetSelection.MapElement)?.let { selection ->
        paths[selection]?.let { onPath(selection, it) }
    }
    return own
        ?: pickStanding(document, tile)
        ?: paths.entries.firstNotNullOfOrNull { (selection, points) -> onPath(selection, points) }
}

/** Stand-ins, then props, then buildings. */
private fun pickStanding(document: EditorDocument, tile: TileCoordinate): MapHit? {
    val map = document.factoryMap
    val levelIds = document.levelCatalog.levels.map { it.id }
    map.unplacedAreas(levelIds).entries.firstOrNull { tile in it.value }?.let {
        return MapHit.Unplaced(it.key, it.value)
    }
    map.props.lastOrNull { tile in it.area }?.let {
        return MapHit.Prop(AssetSelection.MapElement(MapElementKind.PROP, it.id), it.area)
    }
    return map.buildings.lastOrNull { tile in it.area }?.let {
        MapHit.Building(AssetSelection.MapElement(MapElementKind.BUILDING, it.id), it.area)
    }
}
