package com.faultory.editor.model

import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapBelt
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.core.shop.plus
import com.faultory.core.shop.tilesThrough
import java.util.PriorityQueue

/** The outcome of looking for a belt between two levels' buildings. */
sealed interface BeltRoute {
    data class Found(val checkpoints: List<TileCoordinate>) : BeltRoute
    data class Unplaced(val levelId: String) : BeltRoute
    data object NoRoute : BeltRoute
}

/**
 * The shortest belt from a tile beside one building to a tile beside another, within the camera
 * limit, over no building and no other belt. Among equally short ones it takes the fewest turns,
 * counting a turn where the belt does not leave or enter a building head-on.
 */
object BeltRouteProposer {
    fun propose(map: FactoryMap, fromLevelId: String, toLevelId: String): BeltRoute {
        val from = map.buildings.firstOrNull { it.levelId == fromLevelId } ?: return BeltRoute.Unplaced(fromLevelId)
        val to = map.buildings.firstOrNull { it.levelId == toLevelId } ?: return BeltRoute.Unplaced(toLevelId)
        val taken = map.belts.flatMap { tilesThrough(it.checkpoints) }.toSet()
        val limit = map.camera.limit
        val isFree = { tile: TileCoordinate ->
            tile in limit && tile !in taken && map.buildings.none { tile in it.area }
        }
        return Search(isFree, from.area, to.area).run()?.let { BeltRoute.Found(corners(it)) } ?: BeltRoute.NoRoute
    }

    /** Adds the proposed belt of a supply link to [document]; anything but a route leaves it as it is. */
    fun addBelt(document: EditorDocument, fromLevelId: String, toLevelId: String): DocumentEdit<BeltRoute> {
        val route = propose(document.factoryMap, fromLevelId, toLevelId)
        if (route !is BeltRoute.Found) return DocumentEdit(route, document)
        val base = "$fromLevelId-to-$toLevelId"
        val id = generateSequence(1) { it + 1 }
            .map { if (it == 1) base else "$base-$it" }
            .first { !BeltCollection.contains(document, it) }
        val belt = MapBelt(id, fromLevelId, toLevelId, route.checkpoints)
        return DocumentEdit(route, BeltCollection.add(document, belt))
    }

    private fun corners(tiles: List<TileCoordinate>): List<TileCoordinate> {
        // A belt needs two checkpoints, so a single tile is both.
        if (tiles.size == 1) return tiles + tiles
        return tiles.filterIndexed { index, tile ->
            index == 0 || index == tiles.lastIndex ||
                Orientation.between(tiles[index - 1], tile) != Orientation.between(tile, tiles[index + 1])
        }
    }

    /** Dijkstra over tile and heading; [heading] null marks the arrival beside the goal. */
    private class Search(
        private val isFree: (TileCoordinate) -> Boolean,
        private val from: TileRect,
        private val to: TileRect
    ) {
        private data class State(val tile: TileCoordinate, val heading: Orientation?)

        private data class Entry(
            val state: State,
            val length: Int,
            val turns: Int,
            val previous: Entry?
        )

        private val queue = PriorityQueue(compareBy<Entry>({ it.length }, { it.turns }))

        fun run(): List<TileCoordinate>? {
            beside(from).forEach { (tile, towards) ->
                queue += Entry(State(tile, towards.opposite()), length = 0, turns = 0, previous = null)
            }
            val goals = beside(to).groupBy({ it.first }, { it.second })
            val settled = mutableSetOf<State>()
            while (queue.isNotEmpty()) {
                val entry = queue.remove()
                val (tile, heading) = entry.state
                if (heading == null) return pathTo(requireNotNull(entry.previous))
                if (!settled.add(entry.state)) continue
                goals[tile]?.forEach { inward ->
                    val turns = entry.turns + if (inward == heading) 0 else 1
                    queue += Entry(State(tile, null), entry.length, turns, entry)
                }
                stepOn(entry, heading)
            }
            return null
        }

        private fun stepOn(entry: Entry, heading: Orientation) {
            for (next in Orientation.entries) {
                val step = entry.state.tile + next.step()
                if (next == heading.opposite() || !isFree(step)) continue
                val turns = entry.turns + if (next == heading) 0 else 1
                queue += Entry(State(step, next), entry.length + 1, turns, entry)
            }
        }

        /** Every free tile against a side of [area], with the heading that leads from it into [area]. */
        private fun beside(area: TileRect): List<Pair<TileCoordinate, Orientation>> {
            val columns = area.x..area.maxX
            val rows = area.y..area.maxY
            val sides = columns.map { TileCoordinate(it, area.y - 1) to Orientation.NORTH } +
                columns.map { TileCoordinate(it, area.maxY + 1) to Orientation.SOUTH } +
                rows.map { TileCoordinate(area.x - 1, it) to Orientation.EAST } +
                rows.map { TileCoordinate(area.maxX + 1, it) to Orientation.WEST }
            return sides.filter { isFree(it.first) }
        }

        private fun pathTo(end: Entry): List<TileCoordinate> =
            generateSequence(end) { it.previous }.map { it.state.tile }.toList().asReversed()
    }
}
