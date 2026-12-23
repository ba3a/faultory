package com.faultory.core.factorymap

import com.faultory.core.scenery.WallRing
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.core.shop.tilesThrough

/*
 * Where the map puts what it does not author. The game and the editor's canvas both ask here, so
 * the two show the same picture.
 */

private const val UNPLACED_WIDTH = 5
private const val UNPLACED_HEIGHT = 3
private const val UNPLACED_GAP = 1

/**
 * A plain rectangle for every level of [levelIds] without a building, in that order: left to right
 * along the lower edge of the grounds, wrapping to a row above when the grounds run out.
 */
fun FactoryMap.unplacedAreas(levelIds: List<String>): Map<String, TileRect> {
    val built = buildings.map { it.levelId }.toSet()
    val step = UNPLACED_WIDTH + UNPLACED_GAP
    val perRow = ((grounds.width - UNPLACED_GAP) / step).coerceAtLeast(1)
    return levelIds.filterNot { it in built }.withIndex().associate { (index, levelId) ->
        val x = grounds.x + UNPLACED_GAP + index % perRow * step
        val y = grounds.y + UNPLACED_GAP + index / perRow * (UNPLACED_HEIGHT + UNPLACED_GAP)
        levelId to TileRect(x, y, UNPLACED_WIDTH, UNPLACED_HEIGHT)
    }
}

/** The wall cells that the belts and routes pass through. */
fun FactoryMap.wallOpenings(): Set<TileCoordinate> = WallRing.openingsThrough(
    grounds,
    belts.map { tilesThrough(it.checkpoints) } + routes.map { tilesThrough(it.path) }
)
