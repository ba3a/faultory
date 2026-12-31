package com.faultory.core.factorymap

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelUnlockResolver
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.save.GameSave
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.VisitorsSnapshot

enum class BuildingStatus { LOCKED, PLAYABLE, RECOMMENDED }

/** How one level shows on the map. */
data class LevelStatus(
    val levelId: String,
    val status: BuildingStatus,
    val stars: Int,
    /** The level has a completed run, passed or failed; otherwise its building is idle. */
    val isWorking: Boolean,
    val hasUnfinishedShift: Boolean
)

data class FactoryStatus(
    /** In catalog order. */
    val levels: List<LevelStatus>,
    val recommendedLevelId: String?,
    /** The level with the newest completed run, passed or failed. */
    val lastFinishedLevelId: String?
)

object LevelStatusResolver {
    fun resolve(levels: List<LevelDefinition>, context: EvaluationContext): FactoryStatus {
        val unlockedIds = levels.filter { LevelUnlockResolver.isUnlocked(it, context) }.map { it.id }.toSet()
        val recommendedId = recommendedLevelId(levels, unlockedIds, context)
        val statuses = levels.map { level ->
            val save = context.levelSave(level.id)
            LevelStatus(
                levelId = level.id,
                status = when (level.id) {
                    !in unlockedIds -> BuildingStatus.LOCKED
                    recommendedId -> BuildingStatus.RECOMMENDED
                    else -> BuildingStatus.PLAYABLE
                },
                stars = save?.bestStars ?: 0,
                isWorking = save?.lastCompletedRun != null,
                hasUnfinishedShift = save != null && hasUnfinishedShift(level, save)
            )
        }
        val lastFinishedId = levels
            .mapNotNull { level ->
                context.levelSave(level.id)?.lastCompletedRun?.let { level.id to it.completedAtEpochMillis }
            }
            .maxByOrNull { it.second }
            ?.first
        return FactoryStatus(statuses, recommendedId, lastFinishedId)
    }

    private fun recommendedLevelId(
        levels: List<LevelDefinition>,
        unlockedIds: Set<String>,
        context: EvaluationContext
    ): String? {
        fun isOpen(levelId: String) = levelId in unlockedIds && (context.levelSave(levelId)?.bestStars ?: 0) == 0

        val successor = levels
            .mapNotNull { level -> context.levelSave(level.id)?.lastPassedAtEpochMillis?.let { level to it } }
            .maxByOrNull { it.second }
            ?.first
            ?.recommendedNextLevelId
        return successor?.takeIf(::isOpen) ?: levels.map { it.id }.firstOrNull(::isOpen)
    }

    /**
     * The shift is not completed and the player acted in it: its clock started, or the floor or
     * cash differ from a fresh floor. Prep runs the simulation, so what arrives by itself
     * (cleaners, visitors, puddles, lesson bookkeeping) does not count.
     */
    private fun hasUnfinishedShift(level: LevelDefinition, save: GameSave): Boolean {
        val day = save.activeShift.day
        if (day.isCompletionReported) return false
        if (day.hasStarted) return true
        val floor = save.activeShift.floor
        val playersFloor = floor.copy(
            placements = floor.placements.filterNot {
                it is PlacedShopObject.Worker &&
                    (it.workerRole == WorkerRole.CLEANER || it.workerRole == WorkerRole.VISITOR)
            },
            cleanerSpawnedThisShift = false,
            wetTiles = emptyList(),
            lesson = null,
            visitors = VisitorsSnapshot(),
            workerAnimationStates = emptyMap(),
            workerReplanStates = emptyMap()
        )
        return playersFloor != ShopFloorSnapshot(cash = level.startingCash)
    }
}
