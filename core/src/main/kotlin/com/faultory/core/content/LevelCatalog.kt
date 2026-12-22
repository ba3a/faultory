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
    val targetProductIds: List<String> = emptyList()
)

@Serializable
data class LevelStarThresholds(
    val oneStar: Int,
    val twoStar: Int,
    val threeStar: Int
) {
    fun starsFor(deliveredGoodProducts: Int): Int {
        return when {
            deliveredGoodProducts >= threeStar -> 3
            deliveredGoodProducts >= twoStar -> 2
            deliveredGoodProducts >= oneStar -> 1
            else -> 0
        }
    }
}
