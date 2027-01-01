package com.faultory.core.shop.systems

import com.faultory.core.content.FixtureProfile
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.TileWettedEvent
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate

/** Keeps the floor around every leaky barrel wet. Without its barrel, a puddle dries like any other. */
internal class LeakyBarrelSystem(
    private val access: FixtureReads,
    private val wetFloor: WetFloorWrites,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : SimulationSystem {
    override val phase = SimulationPhase.ENVIRONMENT

    override fun step(context: SystemContext) {
        for ((barrel, profile) in access.fixtures<FixtureProfile.LeakyBarrel>()) {
            for (tile in tilesAround(barrel, profile.radiusTiles)) {
                if (wetFloor.mark(tile, profile.wetSeconds)) {
                    events.publish { TileWettedEvent(tile = tile, levelId = it) }
                }
            }
        }
    }

    /** The square around [barrel] without the belts and what machines cover. */
    private fun tilesAround(barrel: PlacedShopObject.Machine, radiusTiles: Int): List<TileCoordinate> {
        val grid = access.grid
        val covered = access.placedMachines.flatMapTo(HashSet(), access::occupiedTilesFor)
        return (barrel.position.x - radiusTiles..barrel.position.x + radiusTiles)
            .flatMap { x ->
                (barrel.position.y - radiusTiles..barrel.position.y + radiusTiles).map { y -> TileCoordinate(x, y) }
            }
            .filter { grid.isBuildable(it) && it !in grid.beltTiles && it !in covered }
    }
}
