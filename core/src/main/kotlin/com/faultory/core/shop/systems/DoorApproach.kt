package com.faultory.core.shop.systems

import com.faultory.core.shop.TileCoordinate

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

    private val doorWays = DoorWays(grid)

    /** A door that reaches no belt even in the empty shop is an authoring fault, and forbids nothing. */
    private val doors: List<TileCoordinate> by lazy {
        grid.doors.filterNot(doorWays::isCutOff).map { it.tile }.distinct()
    }

    private var walls: Set<TileCoordinate>? = null
    private var ways: Map<TileCoordinate, Set<TileCoordinate>?> = emptyMap()

    /** Whether a machine on [footprint], in place of [ignoreObjectId], leaves every door its way. */
    fun staysOpen(footprint: Set<TileCoordinate>, ignoreObjectId: String?): Boolean {
        if (doors.isEmpty()) return true
        val otherMachines = objects.placedMachines
            .filter { it.id != ignoreObjectId }
            .flatMapTo(HashSet()) { occupancy.occupiedTilesFor(it) }
        if (otherMachines != walls) {
            ways = doors.associateWith { doorWays.wayFrom(it, otherMachines) }
            walls = otherMachines
        }
        return ways.all { (door, way) ->
            way == null || footprint.none { it in way } || doorWays.wayFrom(door, otherMachines + footprint) != null
        }
    }
}
