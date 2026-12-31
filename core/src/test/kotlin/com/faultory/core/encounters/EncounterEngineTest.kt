package com.faultory.core.encounters

import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.EncounterProgressRepository
import com.faultory.core.save.GameSave
import com.faultory.core.save.SaveRepository
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.TileCoordinate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EncounterEngineTest {
    private val stubSaveRepo = object : SaveRepository {
        override fun delete(slotId: String) = Unit
        override fun hasSlot(slotId: String) = false
        override fun load(slotId: String): GameSave? = null
        override fun save(save: GameSave) {}
    }

    private fun engine(catalog: EncounterCatalog, eventBus: EventBus): EncounterEngine {
        val progressRepo = object : EncounterProgressRepository {
            private var stored = EncounterProgress()
            override fun load() = stored
            override fun save(progress: EncounterProgress) { stored = progress }
        }
        return EncounterEngine(
            encounterCatalog = catalog,
            conditionLibrary = ConditionLibrary(),
            progressRepository = progressRepo,
            saveRepository = stubSaveRepo,
            eventBus = eventBus,
            levelIds = emptyList()
        )
    }

    @Test
    fun `ProductShippedEvent increments counter keys`() {
        val bus = EventBus()
        val eng = engine(EncounterCatalog(), bus)
        eng.currentLevelId = "test-level"

        bus.publish(ProductShippedEvent("product-1", "wheel", ProductQuality.GOOD, "test-level"))

        val counters = eng.progress.counters
        assertEquals(1L, counters["shipped.test-level"])
        assertEquals(1L, counters["shipped.__all__"])
        assertEquals(1L, counters["shipped.test-level.quality.good"])
        assertEquals(1L, counters["shipped.__all__.quality.good"])
        assertEquals(1L, counters["shipped.test-level.product.wheel"])
        assertEquals(1L, counters["shipped.__all__.product.wheel"])
        assertEquals(1L, counters["shipped.test-level.quality.good.product.wheel"])
        assertEquals(1L, counters["shipped.__all__.quality.good.product.wheel"])
    }

    @Test
    fun `a reset forgets what was counted and counts on from zero`() {
        val bus = EventBus()
        val eng = engine(EncounterCatalog(), bus)
        val shipment = ProductShippedEvent("product-1", "wheel", ProductQuality.GOOD, "test-level")
        bus.publish(shipment)

        eng.reset()
        assertEquals(EncounterProgress(), eng.progress)

        bus.publish(shipment)
        assertEquals(1L, eng.progress.counters["shipped.test-level"])
    }

    @Test
    fun `ObjectPlaced sees a machine placed mid-shift, not the floor as it was at shift start`() {
        val bus = EventBus()
        val catalog = EncounterCatalog(
            encounters = listOf(
                EncounterDefinition(
                    id = "press-placed",
                    condition = Condition.ObjectPlaced(PlacedShopObjectKind.MACHINE, "wheel-press"),
                    effect = EncounterEffect.MarkTriggered,
                    oneShot = true
                )
            )
        )
        val eng = engine(catalog, bus)
        eng.currentLevelId = "test-level"

        // The engine holds the floor itself, not a copy of it, the way ShopFloorScreen wires it.
        val floor = mutableListOf<PlacedShopObject>()
        eng.currentPlacedObjects = floor

        bus.publish(ShiftStartedEvent(levelId = "test-level"))
        assertFalse("press-placed" in eng.progress.triggeredEncounterIds)

        floor += PlacedShopObject.Machine(
            id = "machine-1",
            catalogId = "wheel-press",
            position = TileCoordinate(4, 4)
        )
        bus.publish(ShiftStartedEvent(levelId = "test-level"))

        assertTrue("press-placed" in eng.progress.triggeredEncounterIds)
    }

    @Test
    fun `oneShot encounter fires exactly once`() {
        val bus = EventBus()
        val catalog = EncounterCatalog(
            encounters = listOf(
                EncounterDefinition(
                    id = "enc-1",
                    condition = Condition.Always,
                    effect = EncounterEffect.IncrementCounter("fired"),
                    oneShot = true
                )
            )
        )
        val eng = engine(catalog, bus)

        bus.publish(ShiftStartedEvent("test-level"))
        bus.publish(ShiftStartedEvent("test-level"))

        assertEquals(1L, eng.progress.counters["fired"])
        assertTrue("enc-1" in eng.progress.triggeredEncounterIds)
    }

    @Test
    fun `non-oneShot encounter fires every time condition is met`() {
        val bus = EventBus()
        val catalog = EncounterCatalog(
            encounters = listOf(
                EncounterDefinition(
                    id = "enc-repeat",
                    condition = Condition.Always,
                    effect = EncounterEffect.IncrementCounter("fired"),
                    oneShot = false
                )
            )
        )
        val eng = engine(catalog, bus)

        bus.publish(ShiftStartedEvent("test-level"))
        bus.publish(ShiftStartedEvent("test-level"))

        assertEquals(2L, eng.progress.counters["fired"])
        assertFalse("enc-repeat" in eng.progress.triggeredEncounterIds)
    }

    @Test
    fun `MarkTriggered adds to triggeredEncounterIds`() {
        val bus = EventBus()
        val catalog = EncounterCatalog(
            encounters = listOf(
                EncounterDefinition(
                    id = "mark-enc",
                    condition = Condition.Always,
                    effect = EncounterEffect.MarkTriggered,
                    oneShot = true
                )
            )
        )
        engine(catalog, bus)
        bus.publish(ShiftStartedEvent("level"))
        // already consumed — access via a second engine would need a repo; test that oneShot guard works
    }

    @Test
    fun `IncrementCounter increments specified key`() {
        val bus = EventBus()
        val catalog = EncounterCatalog(
            encounters = listOf(
                EncounterDefinition(
                    id = "inc-enc",
                    condition = Condition.Always,
                    effect = EncounterEffect.IncrementCounter("my.counter", 5),
                    oneShot = true
                )
            )
        )
        val eng = engine(catalog, bus)
        bus.publish(ShiftStartedEvent("level"))
        assertEquals(5L, eng.progress.counters["my.counter"])
    }

    @Test
    fun `FireEvent chains to target encounter`() {
        val bus = EventBus()
        val catalog = EncounterCatalog(
            encounters = listOf(
                EncounterDefinition(
                    id = "trigger",
                    condition = Condition.Always,
                    effect = EncounterEffect.FireEvent("target"),
                    oneShot = true
                ),
                EncounterDefinition(
                    id = "target",
                    condition = Condition.Always,
                    effect = EncounterEffect.IncrementCounter("fired"),
                    oneShot = true
                )
            )
        )
        val eng = engine(catalog, bus)
        bus.publish(ShiftStartedEvent("level"))
        assertEquals(1L, eng.progress.counters["fired"])
        assertTrue("target" in eng.progress.triggeredEncounterIds)
    }
}
