package com.faultory.core.content

import com.faultory.core.TestAssets
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.encounters.NamedCondition
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.RunStaffing
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A counter item is sold in every level once its condition holds, and is no part of the production line. */
class CounterItemTest {
    private val content = FileSystemContentSource(TestAssets.root).load()
    private val levels = content.levelCatalog.levels
    private val conditions =
        ConditionLibrary(
            content.conditionLibrary.namedConditions +
                NamedCondition("boss-unlocked", Condition.LevelCompleted("wheel-works"))
        )
    private val box = counterItem("box", Condition.Ref("boss-unlocked"))
    private val desk = counterItem("desk").copy(
        manuality = Manuality.HUMAN_OPERATED,
        slots = listOf(MachineSlotSpec(x = 0, y = 0, side = Orientation.SOUTH, type = MachineSlotType.OPERATOR)),
        minimumOperatorWorkerIds = listOf("shop-guard")
    )

    @Test
    fun `an unlocked counter item is sold in every level, also in a replayed one, and a locked one in none`() {
        for (level in levels) {
            assertFalse("box" in offeredIds(level, stars = 0), level.id)
            assertEquals(1, offeredIds(level, stars = 1).count { it == "box" }, level.id)
        }
    }

    @Test
    fun `a counter item and a level that share a named condition unlock together`() {
        val boss = levels.first().copy(id = "boss", unlockCondition = Condition.Ref("boss-unlocked"))

        for (stars in 0..1) {
            assertEquals(stars > 0, LevelUnlockResolver.isUnlocked(boss, context(stars)))
            assertEquals(stars > 0, "box" in offeredIds(levels.last(), stars))
        }
    }

    @Test
    fun `a level that lists a counter item neither offers it early nor twice`() {
        val listing = levels.first().let { it.copy(availableMachineIds = it.availableMachineIds + "box") }

        assertEquals(listOf(0, 1), listOf(0, 1).map { stars -> offeredIds(listing, stars).count { it == "box" } })
    }

    @Test
    fun `the level content check ignores counter items`() {
        val catalog = content.shopCatalog.let { it.copy(machines = it.machines + box + desk) }
        val listing = levels.first().let { it.copy(availableMachineIds = it.availableMachineIds + "desk") }

        val problems = (levels + listing).flatMap { LevelContentCheck.problems(it, levels, catalog) }

        assertEquals(emptyList(), problems)
    }

    @Test
    fun `a counter item needs a profile, and a guard if it is operated`() {
        assertFailsWith<IllegalArgumentException> { box.copy(fixtureProfile = null) }
        assertEquals(null, box.requiredOperatorRole())
        assertEquals(WorkerRole.SECURITY, desk.requiredOperatorRole())
    }

    @Test
    fun `a counter item stands on free tiles, and an operated one needs a free operator tile`() {
        val floor = floor(PlacedShopObject.Machine("placed", "box", TileCoordinate(2, 2), Orientation.NORTH))
        fun fits(id: String, x: Int, y: Int) =
            floor.canPlaceObject(PlacedShopObject.Machine("new", id, TileCoordinate(x, y), Orientation.NORTH))

        assertTrue(fits("box", 2, 3))
        assertFalse(fits("box", 2, 2))
        assertFalse(fits("box", 1, 0), "on the belt")
        val beside = listOf(TileCoordinate(2, 1), TileCoordinate(2, 3))
        assertEquals(1, beside.count { fits("desk", it.x, it.y) }, "one of them faces the box")
        assertTrue(fits("desk", 4, 3))
    }

    @Test
    fun `a placed counter item does not change the staffing of a run`() {
        val specs = content.shopCatalog.machines.associateBy { it.id } + ("box" to box) + ("desk" to desk)
        val line = listOf(
            PlacedShopObject.Machine("press", "auto-wheel-press", TileCoordinate(1, 5)),
            PlacedShopObject.Worker("hand", "anywork-1", TileCoordinate(3, 5))
        )
        val items = listOf("box", "desk", "scrap-robot").mapIndexed { index, id ->
            PlacedShopObject.Machine("item-$index", id, TileCoordinate(index, 8))
        }

        assertEquals(RunStaffing(workers = 1, automaticProducers = 1), RunStaffing.of(line, specs))
        assertEquals(RunStaffing.of(line, specs), RunStaffing.of(line + items, specs))
    }

    private fun floor(vararg placements: PlacedShopObject) = ShopFloor(
        blueprint = ShopBlueprint(
            id = "items",
            qualityThresholdPercent = 65f,
            shiftLengthSeconds = 60f,
            floor = TileRect(0, 0, 5, 5),
            conveyorBelts = listOf(ConveyorBelt("belt", listOf(TileCoordinate(0, 0), TileCoordinate(4, 0))))
        ),
        machineSpecsById = listOf(box, desk).associateBy { it.id },
        snapshot = ShopFloorSnapshot(placements.toList())
    )

    private fun offeredIds(level: LevelDefinition, stars: Int): List<String> = PurchaseOfferResolver.offersFor(
        level = level,
        workerProfilesById = content.shopCatalog.workers.associateBy { it.id },
        machineSpecsById = (content.shopCatalog.machines + box).associateBy { it.id },
        evaluationContext = context(stars)
    ).map { it.catalogId }

    /** Wheel Works, the first level, has [stars]; with one or more it is a replay itself. */
    private fun context(stars: Int) = EvaluationContext(
        saveRepository = InMemorySaveRepository().apply {
            save(GameSave.forLevel("wheel-works", "wheel-works", emptyList(), emptyList()).copy(bestStars = stars))
        },
        encounterProgress = EncounterProgress(),
        conditionLibrary = conditions
    )
}
