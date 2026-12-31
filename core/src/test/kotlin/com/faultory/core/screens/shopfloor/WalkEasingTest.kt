package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.content.WorkerProfile
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.TileCoordinate
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WalkEasingTest {
    @Test
    fun `every kind of tile starts and ends on its edges`() {
        for (isFirst in listOf(true, false)) {
            for (isLast in listOf(true, false)) {
                assertEquals(0f, easedWalkProgress(0f, isFirst, isLast))
                assertEquals(1f, easedWalkProgress(1f, isFirst, isLast))
            }
        }
    }

    @Test
    fun `a walk starts and ends slowly, holds its pace between and arrives on time`() {
        val steps = stepsOfWalk(tiles = 4)
        val pace = SPEED * GameConfig.simulationStepSeconds

        assertEquals(TICKS_PER_TILE * 4f, steps.size.toFloat(), 1f)
        assertEquals(4 * GameConfig.tileSize, steps.sum(), 0.01f)
        assertTrue(steps.first() < pace * 0.2f, "starts at ${steps.first()}")
        assertTrue(steps.last() < pace * 0.2f, "ends at ${steps.last()}")
        val cruise = steps.subList(TICKS_PER_TILE + 2, 3 * TICKS_PER_TILE - 2)
        assertTrue(cruise.all { abs(it - pace) < 0.01f }, "cruises at $cruise")
        assertTrue(steps.zipWithNext().all { (a, b) -> abs(a - b) < pace * 0.25f }, "jumps in $steps")
    }

    /** How far the drawn worker moves in each tick until it has arrived. */
    private fun stepsOfWalk(tiles: Int): List<Float> {
        val start = TileCoordinate(5, 5)
        val profile = WorkerProfile("walker", 1, 0, SPEED, "skin", emptyList())
        val floor = ShopFloor(
            blueprint = ShopBlueprint(
                id = "easing",
                qualityThresholdPercent = 90f,
                shiftLengthSeconds = 60f,
                conveyorBelts = emptyList()
            ),
            machineSpecsById = emptyMap(),
            snapshot = ShopFloorSnapshot(
                placements = listOf(
                    PlacedShopObject.Worker(
                        id = "w",
                        catalogId = profile.id,
                        position = start,
                        movementPath = (1..tiles).map { TileCoordinate(start.x + it, start.y) }
                    )
                )
            )
        )
        val geometry = ShopFloorGeometry(floor)
        fun worker() = floor.findObjectById("w") as PlacedShopObject.Worker
        val steps = mutableListOf<Float>()
        var x = geometry.renderPositionFor(worker()).worldX
        while (worker().movementPath.isNotEmpty() && steps.size < 1000) {
            floor.update(GameConfig.simulationStepSeconds, mapOf(profile.id to profile))
            val next = geometry.renderPositionFor(worker()).worldX
            steps += next - x
            x = next
        }
        return steps
    }

    private companion object {
        const val SPEED = 120f
        const val TICKS_PER_TILE = 20
    }
}
