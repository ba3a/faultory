package com.faultory.core.shop.systems

import com.faultory.core.shop.ShopDoor
import com.faultory.core.shop.ShopGrid
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.pathfinding.BeltTraversal
import com.faultory.core.shop.pathfinding.ShortestPathFinder

/** The ways from the doors of [grid] to the tiles beside its belts. A way crosses no belt. */
class DoorWays(private val grid: ShopGrid) {
    private val beltSideTiles: Set<TileCoordinate> by lazy {
        grid.beltTiles.flatMapTo(LinkedHashSet()) { grid.orthogonalNeighbors(it) }.apply { removeAll(grid.beltTiles) }
    }

    /** The shortest way around [walls], or null when they shut [door] in. */
    fun wayFrom(door: TileCoordinate, walls: Set<TileCoordinate> = emptySet()): Set<TileCoordinate>? =
        pathFinder.findPath(grid, door, goals = beltSideTiles - walls, blockedTiles = walls)?.toSet()

    /** A door that reaches no belt even in the empty shop, which is an authoring fault. */
    fun isCutOff(door: ShopDoor): Boolean = wayFrom(door.tile) == null

    private companion object {
        val pathFinder = ShortestPathFinder(BeltTraversal.AVOID)
    }
}
