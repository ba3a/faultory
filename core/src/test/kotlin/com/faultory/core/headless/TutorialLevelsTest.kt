package com.faultory.core.headless

import com.faultory.core.TestAssets
import com.faultory.core.content.FaultyProductStrategy
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelUnlockResolver
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.encounters.ProductDestroyedEvent
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.save.ProductDeliveryStats
import com.faultory.core.save.SaveRepository
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.PurchaseResult
import com.faultory.core.shop.TileCoordinate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The shipped tutorial levels and the unlocks of every level, played without a screen. */
class TutorialLevelsTest {
    private val content = FileSystemContentSource(TestAssets.root).load()
    private val levels = content.levelCatalog.levels

    @Test
    fun `each level unlocks after one star on the previous one`() {
        levels.indices.forEach { passed ->
            val saves = savesWithStars(levels.take(passed), stars = 1)
            val context = EvaluationContext(
                saveRepository = saves,
                encounterProgress = EncounterProgress(),
                conditionLibrary = content.conditionLibrary,
                currentLevelId = null,
                random = Random(0)
            )

            assertEquals(
                levels.take(passed + 1),
                levels.filter { LevelUnlockResolver.isUnlocked(it, context) }
            )
        }
    }

    @Test
    fun `each new item can be bought at the first play of its level`() {
        val newItems = mapOf(
            "wheel-works" to listOf("target-intern", "anywork-1", "wheel-press", "camera-gate"),
            "cat-visit" to listOf("cardboard-box"),
            "spring-shop" to listOf("spring-coiler", "shop-guard", "security-camera"),
            "gear-hall" to listOf("gear-mill", "auto-wheel-press", "weight-checker"),
            "servo-rush" to listOf("servo-station"),
            "office-party" to listOf("snack-table", "coffee-machine"),
            "safety-audit" to listOf("leaky-barrel", "multi-angle-camera-gate", "spectral-camera-gate"),
            "agent-visit" to listOf("paperwork-desk"),
            "system-update" to emptyList(),
            "protest-day" to listOf("scrap-robot")
        )
        val costs = content.shopCatalog.workers.associate { it.id to it.hireCost } +
            content.shopCatalog.machines.associate { it.id to it.installCost }

        levels.forEachIndexed { index, level ->
            val saves = savesWithStars(levels.take(index), stars = 1)
            val session = HeadlessGame(content = content, saveRepository = saves).openLevel(level.id)
            val offered = session.offers().map { it.catalogId }

            newItems.getValue(level.id).forEach { id ->
                assertTrue(id in offered, "${level.id} does not offer $id")
                assertTrue(costs.getValue(id) <= session.cash, "${level.id} cannot pay for $id")
            }
        }
    }

    @Test
    fun `the items of a boss are sold in every level once the level before it has a star, and nowhere before`() {
        assertSoldAfter("wheel-works", setOf("cardboard-box"))
        assertSoldAfter("servo-rush", setOf("snack-table", "coffee-machine"))
        assertSoldAfter("office-party", setOf("leaky-barrel"))
        assertSoldAfter("safety-audit", setOf("paperwork-desk"))
        assertSoldAfter("system-update", setOf("scrap-robot"))
    }

    @Test
    fun `every level with workers sells the robot costume once Safety Audit has a star, and none before`() {
        val before = levels.indexOfFirst { it.id == "safety-audit" }
        for ((passed, sold) in mapOf(before to emptyList(), before + 1 to listOf("robot-costume"))) {
            val saves = savesWithStars(levels.take(passed), stars = 1)
            for (level in levels.filter { it.availableWorkerIds.isNotEmpty() }) {
                val session = HeadlessGame(content = content, saveRepository = saves).openLevel(level.id)
                val worker = session.hireAnyone()
                assertEquals(sold, session.costumeOptions(worker.id).map { it.id }, level.id)
                val cash = session.cash
                assertEquals(sold.isNotEmpty(), session.putOnCostume(worker.id, "robot-costume"), level.id)
                assertEquals(if (sold.isEmpty()) 0 else 20, cash - session.cash, level.id)
                assertEquals(sold.isNotEmpty(), session.takeOffCostume(worker.id), level.id)
            }
        }
    }

    private fun HeadlessLevelSession.hireAnyone(): PlacedShopObject {
        val worker = offers().first { it.kind == PlacedShopObjectKind.WORKER }
        val floor = shopFloor.grid.floor
        val tile = floor.yRange.flatMap { y -> floor.xRange.map { x -> TileCoordinate(x, y) } }
            .first { shopFloor.grid.isBuildable(it) && !shopFloor.isOccupied(it) }
        val result = buyAndPlace(worker.kind, worker.catalogId, tile)
        return assertIs<PurchaseResult.Success>(result).placedObject
    }

    @Test
    fun `Safety Audit offers an untidy and a tidy gate, and nothing that gets around the inspector`() {
        val level = levels.single { it.id == "safety-audit" }
        val session = HeadlessGame(content = content, saveRepository = savesWithStars(levels, stars = 3))
            .openLevel(level.id)
        val offered = session.offers().map { it.catalogId }.toSet()
        val machines = content.shopCatalog.machines.filter { it.id in offered }
        val strategies = machines.filter { it.type == MachineType.QA }
            .associate { it.id to it.qaProfile?.faultyProductStrategy }

        assertEquals(
            mapOf<String, FaultyProductStrategy?>(
                "multi-angle-camera-gate" to FaultyProductStrategy.PUT_ON_FREE_TILE,
                "spectral-camera-gate" to FaultyProductStrategy.DESTROY
            ),
            strategies
        )
        val producers = machines.filter { it.type == MachineType.PRODUCER }
        assertEquals(listOf("wheel-press"), producers.map { it.id })
        assertTrue(producers.all { it.manuality == Manuality.HUMAN_OPERATED })
        assertEquals(emptyList(), level.availableUpgradeIds)
        assertEquals(Condition.Never, level.cleanerSpawnCondition)
    }

    @Test
    fun `Mandatory Update sells producers that need an operator and ones that do not, gates and workers for QA`() {
        val session = HeadlessGame(content = content, saveRepository = savesWithStars(levels, stars = 3))
            .openLevel("system-update")
        val level = levels.single { it.id == "system-update" }

        val producers = content.shopCatalog.machines
            .filter { it.id in level.availableMachineIds && it.type == MachineType.PRODUCER }
        assertEquals(Manuality.entries.toSet(), producers.map { it.manuality }.toSet())
        assertTrue(content.shopCatalog.machines.any { it.id in level.availableMachineIds && it.type == MachineType.QA })
        val offered = session.offers().map { it.catalogId }
        assertTrue(content.shopCatalog.workers.any { it.id in offered && it.profileFor(WorkerRole.QA) != null })
    }

    @Test
    fun `Protest sells nobody, and only machines that need nobody`() {
        val session = HeadlessGame(content = content, saveRepository = savesWithStars(levels, stars = 3))
            .openLevel("protest-day")
        assertTrue(session.offers().none { it.kind == PlacedShopObjectKind.WORKER })

        val offered = content.shopCatalog.machines.filter { it.id in levels.last().availableMachineIds }
        assertTrue(offered.isNotEmpty() && offered.all { it.manuality == Manuality.AUTOMATIC })
        assertEquals(setOf(MachineType.PRODUCER, MachineType.QA), offered.map { it.type }.toSet())
    }

    @Test
    fun `in Protest the feeder belt carries protesters through a station at its end`() {
        val saves = savesWithStars(levels.takeWhile { it.id != "protest-day" }, stars = 1)
        saves.save(completedSave("spring-shop", stars = 1, springs = 20))
        val session = HeadlessGame(content = content, seed = 42, saveRepository = saves).openLevel("protest-day")
        place(session, "servo-station", TileCoordinate(11, 8))
        // Behind the belt, so that it lures the protesters across.
        for (y in 11..16) place(session, "scrap-robot", TileCoordinate(8, y))

        session.runToShiftEnd()

        val counters = session.report().counters
        assertTrue(counters.getValue("worker.machineEntered.protest-day") > 0, "$counters")
        assertEquals(counters["worker.machineEntered.protest-day"], counters["worker.machineLeft.protest-day"])
    }

    private fun assertSoldAfter(levelId: String, items: Set<String>) {
        val before = levels.indexOfFirst { it.id == levelId }
        for ((passed, sold) in mapOf(before to emptySet(), before + 1 to items)) {
            val saves = savesWithStars(levels.take(passed), stars = 1)
            for (level in levels) {
                val offers = HeadlessGame(content = content, saveRepository = saves).openLevel(level.id).offers()
                assertEquals(sold, offers.map { it.catalogId }.filter { it in items }.toSet(), level.id)
            }
        }
    }

    @Test
    fun `Servo Rush turns supplied springs and milled gears into servos`() {
        val session = openServoRush(springs = 20)
        buildServoLine(session)

        session.runToShiftEnd()

        assertServosShipped(session.report())
    }

    @Test
    fun `gears piling up during a long prep do not block the springs`() {
        val session = openServoRush(springs = 20)
        buildServoLine(session)
        session.step(180f)

        session.runToShiftEnd()

        assertServosShipped(session.report())
    }

    @Test
    fun `a station with no gears keeps every supplied spring`() {
        val saves = InMemorySaveRepository()
        saves.save(completedSave("spring-shop", stars = 1, springs = 10))
        val game = HeadlessGame(content = content, seed = 42, saveRepository = saves)
        val destroyed = mutableListOf<ProductDestroyedEvent>()
        game.eventBus.subscribe { if (it is ProductDestroyedEvent) destroyed += it }
        val session = game.openLevel("servo-rush")
        place(session, "servo-station", TileCoordinate(19, 10))

        session.runToShiftEnd()

        val buffered = session.shopFloor.machineRecipeStates.sumOf { it.inputBuffer["spring"] ?: 0 }
        val onBelt = session.activeProducts.count { it.productId == "spring" }
        assertEquals(10, buffered + onBelt)
        assertEquals(emptyList(), destroyed)
    }

    @Test
    fun `Servo Rush gives no stars for shipped gears`() {
        val session = openServoRush(springs = 0)
        place(session, "gear-mill", TileCoordinate(24, 11))

        session.runToShiftEnd()

        val report = session.report()
        val gears = report.productDeliveryStats.single { it.productId == "gear" }
        val oneStar = levels.single { it.id == "servo-rush" }.starThresholds.oneStar
        assertTrue(gears.goodCount >= oneStar, "expected shipped gears, got ${report.productDeliveryStats}")
        assertEquals(0, report.starsEarned)
    }

    @Test
    fun `no cleaner arrives in the first three levels, but one can in the last two of the tutorial`() {
        val saves = savesWithStars(levels, stars = 3)
        val cleanersByLevel = levels.associate { level ->
            level.id to (0L until CLEANER_SEEDS).count { seed ->
                val session = HeadlessGame(content = content, seed = seed, saveRepository = saves)
                    .openLevel(level.id)
                session.step(1f)
                session.placedObjects.any { it is PlacedShopObject.Worker && it.isSpawned }
            }
        }

        listOf("wheel-works", "cat-visit", "spring-shop").forEach { assertEquals(0, cleanersByLevel.getValue(it), it) }
        assertTrue(cleanersByLevel.getValue("gear-hall") > 0)
        assertTrue(cleanersByLevel.getValue("servo-rush") > 0)
    }

    private fun openServoRush(springs: Int): HeadlessLevelSession {
        val saves = InMemorySaveRepository()
        saves.save(completedSave("spring-shop", stars = 1, springs = springs))
        return HeadlessGame(content = content, seed = 42, saveRepository = saves).openLevel("servo-rush")
    }

    /** The mill sits beside the feeder belt, the station at its end. */
    private fun buildServoLine(session: HeadlessLevelSession) {
        place(session, "gear-mill", TileCoordinate(12, 11))
        place(session, "servo-station", TileCoordinate(19, 10))
    }

    private fun place(session: HeadlessLevelSession, machineId: String, tile: TileCoordinate) {
        assertIs<PurchaseResult.Success>(
            session.buyAndPlace(PlacedShopObjectKind.MACHINE, machineId, tile),
            machineId
        )
    }

    private fun assertServosShipped(report: HeadlessRunReport) {
        val servos = report.productDeliveryStats.single { it.productId == "servo" }
        assertTrue(servos.goodCount >= 3, "expected servos from the springs, got ${report.productDeliveryStats}")
        assertTrue(report.starsEarned > 0, "stars from ${report.productDeliveryStats}")
    }

    private fun savesWithStars(passed: List<LevelDefinition>, stars: Int): SaveRepository =
        InMemorySaveRepository().also { saves ->
            passed.forEach { saves.save(completedSave(it.id, stars, springs = 0)) }
        }

    private fun completedSave(levelId: String, stars: Int, springs: Int) = GameSave.forLevel(
        slotId = levelId,
        shopId = levelId,
        unlockedWorkerIds = emptyList(),
        unlockedMachineIds = emptyList(),
        startingCash = 500
    ).copy(
        bestStars = stars,
        lastCompletedRun = CompletedRunStats(
            completedAtEpochMillis = 0,
            goodProductsDelivered = springs,
            faultyProductsDelivered = 0,
            starsEarned = stars,
            passed = true,
            productDeliveryStats = listOf(ProductDeliveryStats(productId = "spring", goodCount = springs))
        )
    )

    private companion object {
        const val CLEANER_SEEDS = 20L
    }
}
