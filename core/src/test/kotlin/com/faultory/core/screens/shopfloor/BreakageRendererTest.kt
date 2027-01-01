package com.faultory.core.screens.shopfloor

import com.faultory.core.capture.ChromePreset
import com.faultory.core.screens.worldview.AllVisible
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility
import com.faultory.core.shop.FloorTuning
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BreakageRendererTest {
    private val broken = PlacedShopObject.Machine("press", "wheel-press", TileCoordinate(2, 2), Orientation.NORTH)
        .copy(isBroken = true)
    private val inRepair = broken.copy(repairSeconds = 3f)

    private fun renderer(visibility: ChromeVisibility) = BreakageRenderer(
        ShopFloor(
            ShopBlueprint(
                id = "breakage-test",
                qualityThresholdPercent = 65f,
                shiftLengthSeconds = 300f,
                floor = TileRect(0, 0, 10, 10),
                conveyorBelts = emptyList(),
                floorTuning = FloorTuning(repairSeconds = 4f)
            ),
            machineSpecsById = emptyMap()
        ),
        visibility
    )

    @Test
    fun `only a repair has progress`() {
        assertNull(renderer(AllVisible).repairProgressOf(broken))
        assertEquals(0.25f, renderer(AllVisible).repairProgressOf(inRepair))
    }

    @Test
    fun `the progress hides through its own element`() {
        assertNull(renderer { it != ChromeElement.REPAIR_PROGRESS }.repairProgressOf(inRepair))
        assertNull(renderer { it in ChromePreset.CLEAN.visibleElements }.repairProgressOf(inRepair))
    }
}
