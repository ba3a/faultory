package com.faultory.core.factorymap

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.DayProgress
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.shop.LessonSnapshot
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.VisitorsSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LevelStatusResolverTest {
    private val levels = listOf(
        level("a", next = "b"),
        level("b", next = "c", unlock = Condition.LevelCompleted("a")),
        level("c", unlock = Condition.LevelCompleted("b")),
        level("d")
    )

    @Test
    fun `a new player is recommended the first level and the rest is locked or playable`() {
        val status = resolve()

        assertEquals(
            listOf(BuildingStatus.RECOMMENDED, BuildingStatus.LOCKED, BuildingStatus.LOCKED, BuildingStatus.PLAYABLE),
            status.levels.map { it.status }
        )
        assertEquals("a", status.recommendedLevelId)
        assertNull(status.lastFinishedLevelId)
    }

    @Test
    fun `the successor of the last passed level is recommended before an earlier starless level`() {
        val status = resolve(passed("d", at = 10), passed("a", at = 20))

        assertEquals("b", status.recommendedLevelId)
        assertEquals(BuildingStatus.RECOMMENDED, status.of("b").status)
        assertEquals(1, status.of("a").stars)
    }

    @Test
    fun `without an open successor the first unlocked starless level is recommended`() {
        val status = resolve(passed("a", at = 10), passed("d", at = 20))

        assertEquals("b", status.recommendedLevelId)
    }

    @Test
    fun `a successor with stars or still locked is not recommended`() {
        assertEquals("c", resolve(passed("b", at = 5), passed("a", at = 20)).recommendedLevelId)

        val lockedSuccessor = listOf(level("a", next = "b"), level("b", unlock = Condition.Never), level("c"))
        assertEquals("c", resolve(passed("a", at = 1), catalog = lockedSuccessor).recommendedLevelId)
    }

    @Test
    fun `nothing is recommended when every unlocked level has stars`() {
        val status = resolve(passed("a", 1), passed("b", 2), passed("c", 3), passed("d", 4))

        assertNull(status.recommendedLevelId)
        assertTrue(status.levels.all { it.status == BuildingStatus.PLAYABLE })
    }

    @Test
    fun `the newest completed run is the last finished level and any run makes it work`() {
        val status = resolve(passed("a", at = 10), failed("d", at = 30))

        assertEquals("d", status.lastFinishedLevelId)
        assertTrue(status.of("a").isWorking)
        assertTrue(status.of("d").isWorking)
        assertFalse(status.of("b").isWorking)
    }

    @Test
    fun `an untouched shift is not unfinished`() {
        assertFalse(resolve(save("a")).of("a").hasUnfinishedShift)
    }

    @Test
    fun `what arrives during prep does not make a shift unfinished`() {
        val floor = ShopFloorSnapshot(
            placements = listOf(worker(WorkerRole.CLEANER), worker(WorkerRole.VISITOR)),
            cash = STARTING_CASH,
            cleanerSpawnedThisShift = true,
            lesson = LessonSnapshot(),
            visitors = VisitorsSnapshot(announcedWaveIds = listOf("wave-1"))
        )

        assertFalse(resolve(save("a", floor = floor)).of("a").hasUnfinishedShift)
    }

    @Test
    fun `a started clock, a placed unit or spent cash make a shift unfinished`() {
        val acted = listOf(
            save("a", day = DayProgress(hasStarted = true)),
            save("a", floor = ShopFloorSnapshot(listOf(worker(WorkerRole.QA)), cash = STARTING_CASH)),
            save("a", floor = ShopFloorSnapshot(cash = STARTING_CASH - 1))
        )

        acted.forEach { assertTrue(resolve(it).of("a").hasUnfinishedShift, it.activeShift.toString()) }
    }

    @Test
    fun `a completed shift is not unfinished`() {
        val day = DayProgress(hasStarted = true, isCompletionReported = true)

        assertFalse(resolve(save("a", day = day)).of("a").hasUnfinishedShift)
    }

    private fun resolve(vararg saves: GameSave, catalog: List<LevelDefinition> = levels): FactoryStatus {
        val repository = InMemorySaveRepository()
        saves.forEach(repository::save)
        return LevelStatusResolver.resolve(
            catalog,
            EvaluationContext(repository, EncounterProgress(), ConditionLibrary())
        )
    }

    private fun FactoryStatus.of(levelId: String) = levels.single { it.levelId == levelId }

    private fun level(id: String, next: String? = null, unlock: Condition = Condition.Always) = LevelDefinition(
        id = id,
        shopAssetPath = "$id.json",
        starThresholds = LevelStarThresholds(1, 2, 3),
        recommendedNextLevelId = next,
        unlockCondition = unlock,
        availableWorkerIds = emptyList(),
        availableMachineIds = emptyList(),
        startingCash = STARTING_CASH
    )

    private fun save(
        levelId: String,
        day: DayProgress = DayProgress(),
        floor: ShopFloorSnapshot = ShopFloorSnapshot(cash = STARTING_CASH)
    ): GameSave {
        val fresh = GameSave.forLevel(levelId, levelId, emptyList(), emptyList(), STARTING_CASH)
        return fresh.copy(activeShift = fresh.activeShift.copy(day = day, floor = floor))
    }

    private fun passed(levelId: String, at: Long) =
        save(levelId).copy(lastCompletedRun = run(at, stars = 1), bestStars = 1, lastPassedAtEpochMillis = at)

    private fun failed(levelId: String, at: Long) = save(levelId).copy(lastCompletedRun = run(at, stars = 0))

    private fun run(at: Long, stars: Int) = CompletedRunStats(at, 0, 0, stars, stars > 0, emptyList())

    private fun worker(role: WorkerRole) =
        PlacedShopObject.Worker(id = "w", catalogId = "w", position = TileCoordinate(1, 1), workerRole = role)

    private companion object {
        const val STARTING_CASH = 100
    }
}
