package com.faultory.core.screens.shopfloor

import com.faultory.core.i18n.useShippedTexts
import com.faultory.core.shop.MachineUpdateState
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpdateCounterRendererTest {
    @BeforeTest
    fun setUp() = useShippedTexts()

    private val stopped = PlacedShopObject.Machine("stopped", "press", TileCoordinate(2, 2), Orientation.NORTH)
    private val later = stopped.copy(id = "later", position = TileCoordinate(4, 2))

    private fun renderer(remainingSeconds: Float) = UpdateCounterRenderer(
        ShopFloor(
            ShopBlueprint(
                id = "counter-test",
                qualityThresholdPercent = 65f,
                shiftLengthSeconds = 300f,
                floor = TileRect(0, 0, 10, 10),
                conveyorBelts = emptyList()
            ),
            machineSpecsById = emptyMap(),
            snapshot = ShopFloorSnapshot(
                placements = listOf(stopped, later),
                machineUpdates = listOf(
                    MachineUpdateState(
                        waveId = "update",
                        groups = listOf(listOf("stopped"), listOf("later")),
                        secondsPerGroup = 15f,
                        remainingSeconds = remainingSeconds
                    )
                )
            )
        )
    )

    @Test
    fun `only a machine that stands still has a counter, which never shows 0`() {
        assertEquals("15 s", renderer(remainingSeconds = 15f).textOver(stopped))
        assertEquals("1 s", renderer(remainingSeconds = 0.2f).textOver(stopped))
        assertNull(renderer(remainingSeconds = 15f).textOver(later))
    }
}
