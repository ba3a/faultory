package com.faultory.core.shop.systems

import com.faultory.core.content.FixtureProfile
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.manhattanDistanceTo

/** What it takes to find the counter items on the floor and measure how far they are. */
internal interface FixtureReads : ShopWorld, PlacedObjectReads, OccupancyReads

/** The counter items that work, with a profile of type [P], in placement order. */
internal inline fun <reified P : FixtureProfile> FixtureReads.fixtures(): List<Pair<PlacedShopObject.Machine, P>> =
    workingMachines.mapNotNull { machine ->
        (machineSpecsById[machine.catalogId]?.fixtureProfile as? P)?.let { machine to it }
    }

/** Where somebody stands to operate a machine or to inspect a belt, now or after an assignment. */
internal fun <A> A.workplaceTiles(): Set<TileCoordinate> where A : PlacedObjectReads, A : OccupancyReads {
    val tiles = placedMachines.flatMapTo(HashSet()) { machine -> slotPositionsFor(machine).map { it.accessTile } }
    return placedWorkers.mapNotNullTo(tiles) { it.qaPostTile }
}

/** From [tile] to the nearest tile that [unit] covers. */
internal fun FixtureReads.distanceBetween(unit: PlacedShopObject, tile: TileCoordinate): Int =
    occupiedTilesFor(unit).minOf { it.manhattanDistanceTo(tile) }
