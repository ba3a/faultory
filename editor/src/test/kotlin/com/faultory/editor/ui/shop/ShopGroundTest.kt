package com.faultory.editor.ui.shop

import com.faultory.core.content.WallSegment
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.WallPin
import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.shopSceneryExtent
import com.faultory.editor.repository.AssetRepository
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ShopGroundTest {
    private val root = EditorFixtures.copyToTempDir("shop-ground-")
    private val document = AssetRepository(root).load()

    @AfterTest
    fun tearDown() {
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    @Test
    fun `the ground covers what the camera can show, with the belt openings and pins`() {
        val shipped = document.blueprints.getValue("shops/wheel-works.json")
        val floor = shipped.floor
        val pin = WallPin(5, floor.maxY + 1, "brick_far")
        val belt = shipped.conveyorBelts.single()
            .copy(checkpoints = listOf(TileCoordinate(floor.x, 13), TileCoordinate(10, 13)))
        val blueprint = shipped.copy(
            conveyorBelts = listOf(belt),
            scenery = shipped.scenery.copy(wallPins = listOf(pin)),
        )

        val ground = shopGround(blueprint, document.sceneryContent())

        assertEquals(shopSceneryExtent(blueprint), ground.cells)
        val walls = ground.layout.walls.associateBy { TileCoordinate(it.x, it.y) }
        assertEquals(WallSegment.LEFT_OPENING, walls.getValue(TileCoordinate(floor.x - 1, 13)).segment)
        assertEquals(0, walls.getValue(TileCoordinate(pin.x, pin.y)).pieceIndex)
    }
}
