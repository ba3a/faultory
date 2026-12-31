package com.faultory.core.content

import com.faultory.core.encounters.Condition
import kotlinx.serialization.Serializable

@Serializable
data class LevelCatalog(
    val levels: List<LevelDefinition>
)

@Serializable
data class LevelDefinition(
    val id: String,
    val shopAssetPath: String,
    val starThresholds: LevelStarThresholds,
    val recommendedNextLevelId: String? = null,
    val unlockCondition: Condition = Condition.Always,
    val supplyingLevelIds: List<String> = emptyList(),
    val availableWorkerIds: List<String>,
    val availableMachineIds: List<String>,
    /** Workers and machines a unit of this level may be upgraded to; empty means no upgrades. */
    val availableUpgradeIds: List<String> = emptyList(),
    val startingCash: Int = 0,
    /** Cleaners may arrive only while this holds. */
    val cleanerSpawnCondition: Condition = Condition.Never,
    /** Only good deliveries of these products count for stars; empty means every product. */
    val targetProductIds: List<String> = emptyList(),
    /** Guarantees that make sure the level's lesson happens; null leaves every roll to chance. */
    val lesson: LevelLesson? = null,
    val waves: List<LevelWave> = emptyList()
)

/** What bounded luck guarantees. Every field off, or 0, guarantees nothing. */
@Serializable
data class LevelLesson(
    val noSabotage: Boolean = false,
    /** The first production defect comes no later than this product; 0 for no guarantee. */
    val defectByProduct: Int = 0,
    val catchFirstFaulty: Boolean = false,
    /** 0 for no limit. */
    val maxDefectsInARow: Int = 0,
    /** No sabotage before the first delivery, and one at the first chance after it. */
    val sabotageAfterFirstDelivery: Boolean = false
)

@Serializable
data class LevelStarThresholds(
    val oneStar: Int,
    val twoStar: Int,
    val threeStar: Int
) {
    /** The counts that earn a star, in order. */
    val goals: List<Int> get() = listOf(oneStar, twoStar, threeStar)

    fun starsFor(deliveredGoodProducts: Int): Int {
        return when {
            deliveredGoodProducts >= threeStar -> 3
            deliveredGoodProducts >= twoStar -> 2
            deliveredGoodProducts >= oneStar -> 1
            else -> 0
        }
    }
}
