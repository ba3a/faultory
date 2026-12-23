package com.faultory.core.screens.factorymap

import com.faultory.core.content.LevelDefinition
import com.faultory.core.factorymap.BuildingStatus
import com.faultory.core.factorymap.FactoryStatus
import com.faultory.core.save.GameSave
import com.faultory.core.save.SaveRepository

/** The card of every level in [status], from its save. */
fun levelCards(status: FactoryStatus, saveOf: (String) -> GameSave?): Map<String, LevelCard> =
    status.levels.associate { level ->
        val save = saveOf(level.levelId)
        level.levelId to LevelCard(
            levelId = level.levelId,
            isLocked = level.status == BuildingStatus.LOCKED,
            isRecommended = level.status == BuildingStatus.RECOMMENDED,
            stars = level.stars,
            lastRun = save?.lastCompletedRun?.let { LastRun(it.goodProductsDelivered, it.qualityPercent) },
            hasUnfinishedShift = level.hasUnfinishedShift,
            isShiftFinished = save?.activeShift?.day?.isCompletionReported == true,
            isWorking = level.isWorking
        )
    }

/** Discards [level]'s saved shift for a new one; stars and the last run stay. */
fun startNewRun(saveRepository: SaveRepository, level: LevelDefinition) {
    val save = saveRepository.load(level.id) ?: return
    saveRepository.save(save.resetForReplay(save.activeShift.shopId, level.startingCash))
}
