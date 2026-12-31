package com.faultory.core.screens.shopfloor

import com.faultory.core.effects.Bounce
import com.faultory.core.effects.CashText
import com.faultory.core.effects.EffectCatalog
import com.faultory.core.effects.EffectSpec
import com.faultory.core.effects.EventEffect
import com.faultory.core.encounters.ObjectPlacedEvent
import com.faultory.core.encounters.ProductQuality
import com.faultory.core.encounters.ProductShippedEvent
import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.TileCoordinate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FloorEffectsTest {
    private val worker = PlacedShopObject.Worker("w", "line-inspector", TileCoordinate(5, 9))
    private val shopFloor = ShopFloor(
        blueprint = ShopBlueprint(
            id = "effect-test",
            qualityThresholdPercent = 90f,
            shiftLengthSeconds = 60f,
            conveyorBelts = listOf(
                ConveyorBelt(id = "belt-1", checkpoints = listOf(TileCoordinate(5, 10), TileCoordinate(9, 10)))
            )
        ),
        machineSpecsById = emptyMap(),
        snapshot = ShopFloorSnapshot(placements = listOf(worker))
    )
    private val geometry = ShopFloorGeometry(shopFloor)
    private val effects = FloorEffects(
        EffectCatalog(
            effects = listOf(
                EffectSpec("sale", seconds = 0.2f, cashText = CashText("#00FF00", "#FF0000", seconds = 1f)),
                EffectSpec("hop", seconds = 0.2f, bounce = Bounce(height = 10f, seconds = 0.4f))
            ),
            eventEffects = listOf(
                EventEffect("shipped", "sale", suffix = "quality.good"),
                EventEffect("object.placed", "hop"),
                EventEffect("object.placed", "gone")
            )
        ),
        FloorEventPlaces(shopFloor, geometry)::placeOf
    )

    private fun ship(quality: ProductQuality) =
        effects.happened(ProductShippedEvent("p", "wheel", quality, TileCoordinate(7, 10), 5, levelId = null))

    private fun place(unitId: String) = effects.happened(
        ObjectPlacedEvent(unitId, worker.kind, worker.catalogId, worker.position, cost = 30, levelId = null)
    )

    @Test
    fun `an effect shows in the middle of the event's tile, with its price, until its last part is over`() {
        ship(ProductQuality.FAULTY)
        assertTrue(effects.active.isEmpty())

        ship(ProductQuality.GOOD)
        val sale = effects.active.single()
        assertEquals(shopFloor.grid.worldXFor(TileCoordinate(7, 10)) + 20f, sale.x)
        assertEquals(5, sale.cashChange)

        effects.update(0.5f)
        assertEquals(1f, sale.progress)
        assertEquals(0.5f, sale.cashTextProgress)
        effects.update(0.6f)
        assertTrue(effects.active.isEmpty())
    }

    @Test
    fun `a placed unit hops and lands where it was, and no other unit moves`() {
        place("w")
        assertEquals(-30, effects.active.single().cashChange)
        assertEquals(0f, effects.liftOf("w"))

        effects.update(0.1f)
        assertTrue(effects.liftOf("w") > 0f)
        assertEquals(0f, effects.liftOf("other"))
        val frame = ShopFloorFrameFactory(shopFloor, geometry, effects::liftOf).capture()
        assertEquals(effects.liftOf("w"), frame.liftOf(worker))
        assertEquals(geometry.renderPositionFor(worker), frame.renderPositionOf(worker))

        effects.update(0.4f)
        assertEquals(0f, effects.liftOf("w"))
    }

    @Test
    fun `an effect still shows for a unit that has left the floor`() {
        place("sold-already")
        assertEquals(shopFloor.grid.worldYFor(worker.position) + 20f, effects.active.single().y)
    }
}
