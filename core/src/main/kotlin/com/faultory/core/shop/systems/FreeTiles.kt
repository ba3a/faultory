package com.faultory.core.shop.systems

import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.manhattanDistanceTo

/** Where a product can be put down. */
internal class FreeTiles(private val world: ShopWorld, private val occupancy: OccupancyReads) {
    private val grid get() = world.grid

    /** Whether nothing is on [tile], except perhaps the product [productId]. */
    fun isFree(tile: TileCoordinate, productId: String? = null): Boolean =
        grid.isBuildable(tile) && !occupancy.isOccupied(tile, ignoreProductId = productId)

    /** The free tile off the belts that is nearest to [origin], or null when the floor is full. */
    fun nearestOnFloor(origin: Set<TileCoordinate>): TileCoordinate? = nearest(origin) { it !in grid.beltTiles }

    /** The free [allowed] tile nearest to [origin], never one of a door. Ties go to the lower y, then x. */
    fun nearest(origin: Set<TileCoordinate>, allowed: (TileCoordinate) -> Boolean): TileCoordinate? =
        grid.floor.xRange.asSequence()
            .flatMap { x -> grid.floor.yRange.asSequence().map { y -> TileCoordinate(x, y) } }
            .filter { allowed(it) && it !in grid.doorTiles && isFree(it) }
            .minWithOrNull(
                compareBy<TileCoordinate> { tile -> origin.minOf { tile.manhattanDistanceTo(it) } }
                    .thenBy { it.y }
                    .thenBy { it.x }
            )
}
