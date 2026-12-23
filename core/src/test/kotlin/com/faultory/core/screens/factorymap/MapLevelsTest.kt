package com.faultory.core.screens.factorymap

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.factorymap.BuildingStatus
import com.faultory.core.factorymap.FactoryStatus
import com.faultory.core.factorymap.LevelStatus
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.DayProgress
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class MapLevelsTest {
    private val level = LevelDefinition(
        id = "a",
        shopAssetPath = "shops/a.json",
        starThresholds = LevelStarThresholds(1, 2, 3),
        availableWorkerIds = emptyList(),
        availableMachineIds = emptyList(),
        startingCash = 50
    )

    @Test
    fun `cards follow the statuses and the saves`() {
        val run = CompletedRunStats(10, 4, 1, 2, true, emptyList())
        val fresh = GameSave.forLevel("finished", "shop", emptyList(), emptyList(), 0)
        val saves = mapOf(
            "finished" to fresh.copy(
                activeShift = fresh.activeShift.copy(day = DayProgress(isCompletionReported = true)),
                lastCompletedRun = run
            ),
            "started" to GameSave.forLevel("started", "shop", emptyList(), emptyList(), 0)
        )
        val status = FactoryStatus(
            levels = listOf(
                LevelStatus("finished", BuildingStatus.PLAYABLE, 2, true, false),
                LevelStatus("started", BuildingStatus.RECOMMENDED, 0, false, true),
                LevelStatus("locked", BuildingStatus.LOCKED, 0, false, false)
            ),
            recommendedLevelId = "started",
            lastFinishedLevelId = "finished"
        )

        val cards = levelCards(status, saves::get)
        val lastRun = LastRun(run.goodProductsDelivered, run.qualityPercent)

        assertEquals(
            listOf(
                LevelCard("finished", false, false, 2, lastRun, false, true, isWorking = true),
                LevelCard("started", false, true, 0, null, true, false, isWorking = false),
                LevelCard("locked", true, false, 0, null, false, false, isWorking = false)
            ),
            status.levels.map { cards.getValue(it.levelId) }
        )
    }

    @Test
    fun `a new run keeps the stars and the last run`() {
        val run = CompletedRunStats(10, 4, 1, 2, true, emptyList())
        val fresh = GameSave.forLevel("a", "shop", emptyList(), emptyList(), 0)
        val saves = InMemorySaveRepository()
        saves.save(
            fresh.copy(
                activeShift = fresh.activeShift.copy(day = DayProgress(isCompletionReported = true)),
                lastCompletedRun = run,
                bestStars = 2,
                lastPassedAtEpochMillis = 10
            )
        )

        startNewRun(saves, level)

        val save = requireNotNull(saves.load("a"))
        assertFalse(save.activeShift.day.isCompletionReported)
        assertEquals(50, save.activeShift.floor.cash)
        assertEquals("shop", save.activeShift.shopId)
        assertEquals(2, save.bestStars)
        assertEquals(run, save.lastCompletedRun)
        assertEquals(10, save.lastPassedAtEpochMillis)
    }
}
