package com.faultory.editor.validation

import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopDoor
import com.faultory.core.shop.ShopGrid
import com.faultory.core.shop.plus
import com.faultory.core.shop.systems.DoorWays

/** What is wrong with the doors of a shop. */
object DoorIssues {
    fun of(blueprint: ShopBlueprint): List<ValidationIssue> {
        val grid = ShopGrid(blueprint)
        val ways = DoorWays(grid)
        val ids = mutableSetOf<String>()
        return blueprint.doors.flatMapIndexed { index, door ->
            val field = "doors[$index]"
            listOfNotNull(
                error("$field.id", "Door id must not be blank").takeIf { door.id.isBlank() },
                error("$field.id", "Duplicate door id '${door.id}'").takeUnless { ids.add(door.id) },
            ) + placeIssues(door, field, grid, ways)
        }
    }

    private fun placeIssues(door: ShopDoor, field: String, grid: ShopGrid, ways: DoorWays): List<ValidationIssue> {
        val tile = door.tile
        val place = "Door '${door.id}' at tile (${tile.x}, ${tile.y})"
        if (!grid.isBuildable(tile) || !grid.isShippingEdge(tile)) {
            return listOf(error("$field.tile", "$place is not at the edge of the floor"))
        }
        if (tile in grid.beltTiles) return listOf(error("$field.tile", "$place is on a belt"))
        return listOfNotNull(
            error("$field.side", "$place has no wall on its ${door.side} side")
                .takeIf { grid.isBuildable(tile + door.side.step()) },
            error("$field.tile", "$place cannot reach a belt, even in the empty shop").takeIf { ways.isCutOff(door) },
        )
    }

    private fun error(field: String, message: String) = ValidationIssue(Severity.ERROR, message, fieldName = field)
}
