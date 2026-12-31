package com.faultory.core.shop.systems

import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.pathfinding.BeltTraversal
import com.faultory.core.shop.pathfinding.ShortestPathFinder

/**
 * Whether each door still has a way to some tile beside a belt. Only machines and belts are walls:
 * products and people move away.
 *
 * Hints and bots ask per tile, so the way from each door is kept until a machine changes, and only a
 * footprint on that way needs a new search.
 */
internal class DoorApproach(
    private val world: ShopWorld,
    private val objects: PlacedObjectReads,
    private val occupancy: OccupancyReads
) {
    private val grid get() = world.grid

    private val beltSideTiles: Set<TileCoordinate> by lazy {
        grid.beltTiles.flatMapTo(LinkedHashSet()) { grid.orthogonalNeighbors(it) }.apply { removeAll(grid.beltTiles) }
    }

    /** A door that reaches no belt even in the empty shop is an authoring fault, and forbids nothing. */
    private val doors: List<TileCoordinate> by lazy { grid.doorTiles.filter { wayFrom(it, emptySet()) != null } }

    private var walls: Set<TileCoordinate>? = null
    private var ways: Map<TileCoordinate, Set<TileCoordinate>?> = emptyMap()

    /** Whether a machine on [footprint], in place of [ignoreObjectId], leaves every door its way. */
    fun staysOpen(footprint: Set<TileCoordinate>, ignoreObjectId: String?): Boolean {
        if (doors.isEmpty()) return true
        val otherMachines = objects.placedMachines
            .filter { it.id != ignoreObjectId }
            .flatMapTo(HashSet()) { occupancy.occupiedTilesFor(it) }
        if (otherMachines != walls) {
            ways = doors.associateWith { wayFrom(it, otherMachines) }
            walls = otherMachines
        }
        return ways.all { (door, way) ->
            way == null || footprint.none { it in way } || wayFrom(door, otherMachines + footprint) != null
        }
    }

    private fun wayFrom(door: TileCoordinate, walls: Set<TileCoordinate>): Set<TileCoordinate>? =
        pathFinder.findPath(grid, door, goals = beltSideTiles - walls, blockedTiles = walls)?.toSet()

    private companion object {
        val pathFinder = ShortestPathFinder(BeltTraversal.AVOID)
    }
}
