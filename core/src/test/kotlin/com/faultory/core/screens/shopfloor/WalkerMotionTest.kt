package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.content.WorkerProfile
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.TileCoordinate
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WalkerMotionTest {
    private val profile = WorkerProfile("walker", 1, 0, SPEED, "skin", emptyList())
    private val start = TileCoordinate(5, 5)
    private val floor = ShopFloor(
        blueprint = ShopBlueprint(
            id = "motion",
            qualityThresholdPercent = 90f,
            shiftLengthSeconds = 60f,
            conveyorBelts = emptyList()
        ),
        machineSpecsById = emptyMap(),
        snapshot = ShopFloorSnapshot(
            placements = listOf(
                worker("w", start).copy(movementPath = listOf(TileCoordinate(6, 5), TileCoordinate(7, 5)))
            )
        )
    )
    private val geometry = ShopFloorGeometry(floor)
    private val walker get() = floor.findObjectById("w") as PlacedShopObject.Worker
    private var largestStep = 0f

    init {
        geometry.walkers.advance(0f)
    }

    @Test
    fun `a worker waits for a taken tile and never jumps`() {
        floor.placeObject(worker("other", TileCoordinate(6, 5)))
        geometry.walkers.advance(0f)

        run(ticks = TICKS_PER_TILE - 2)

        assertEquals(SpriteAction.IDLE.id, geometry.walkers.actionOf(walker))
        assertEquals(floor.grid.worldXFor(start), geometry.renderPositionFor(walker).worldX)
        run(ticks = 60)
        assertEquals(floor.grid.worldXFor(start), geometry.renderPositionFor(walker).worldX)
        assertEquals(0f, largestStep)
    }

    @Test
    fun `a worker stopped on its way turns round and walks back`() {
        run(ticks = TICKS_PER_TILE * 3 / 4)
        floor.placeObject(worker("other", TileCoordinate(6, 5)))
        run(ticks = TICKS_PER_TILE / 4 + 3)

        assertTrue(walker.movementPath.isEmpty())
        assertTrue(geometry.renderPositionFor(walker).worldX > floor.grid.worldXFor(start))
        assertEquals(SpriteAction.WALK.id, geometry.walkers.actionOf(walker))
        assertEquals(Orientation.WEST, geometry.walkers.orientationOf(walker))

        run(ticks = 60)
        assertEquals(floor.grid.worldXFor(start), geometry.renderPositionFor(walker).worldX)
        assertEquals(SpriteAction.IDLE.id, geometry.walkers.actionOf(walker))
        assertTrue(largestStep < MAX_STEP, "jumped $largestStep")
    }

    @Test
    fun `a new route through the tile ahead does not start the step again`() {
        val moving = worker("m", start).copy(movementPath = listOf(TileCoordinate(6, 5)), movementProgress = 0.6f)

        moving.followPath(listOf(TileCoordinate(6, 5), TileCoordinate(6, 6)))
        assertEquals(0.6f, moving.movementProgress)

        moving.followPath(listOf(TileCoordinate(5, 6)))
        assertEquals(0f, moving.movementProgress)
    }

    private fun run(ticks: Int) = repeat(ticks) {
        val before = geometry.renderPositionFor(walker)
        floor.update(GameConfig.simulationStepSeconds, mapOf(profile.id to profile))
        geometry.walkers.advance(GameConfig.simulationStepSeconds)
        val after = geometry.renderPositionFor(walker)
        largestStep = maxOf(largestStep, hypot(after.worldX - before.worldX, after.worldY - before.worldY))
    }

    private fun worker(id: String, tile: TileCoordinate) =
        PlacedShopObject.Worker(id = id, catalogId = profile.id, position = tile)

    private companion object {
        const val SPEED = 80f
        const val TICKS_PER_TILE = 30

        /** The fastest a worker is ever drawn: its walk, eased, while it also closes a gap. */
        const val MAX_STEP = 5f
    }
}
