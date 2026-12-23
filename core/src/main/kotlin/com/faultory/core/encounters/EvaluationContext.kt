package com.faultory.core.encounters

import com.faultory.core.factorymap.FactoryMetrics
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.GameSave
import com.faultory.core.save.SaveRepository
import com.faultory.core.shop.PlacedShopObject
import java.time.MonthDay
import kotlin.random.Random

class EvaluationContext(
    val saveRepository: SaveRepository,
    val encounterProgress: EncounterProgress,
    val conditionLibrary: ConditionLibrary,
    val currentLevelId: String? = null,
    val placedObjects: List<PlacedShopObject>? = null,
    val random: Random = Random.Default,
    /** Every level of the factory; needed only to read whole-factory metrics. */
    private val levelIds: List<String>? = null,
    private val dateSource: () -> MonthDay = { MonthDay.now() }
) {
    private val loadedSaves: HashMap<String, GameSave?> = HashMap()

    val today: MonthDay by lazy { dateSource() }

    private val wholeFactory: FactoryMetrics by lazy {
        metricsOf(checkNotNull(levelIds) { "Whole-factory metrics need the level ids" })
    }

    /** Metrics of one level, or of the whole factory when [levelId] is null. */
    fun factoryMetrics(levelId: String?): FactoryMetrics =
        if (levelId == null) wholeFactory else metricsOf(listOf(levelId))

    private fun metricsOf(ids: List<String>) = FactoryMetrics(ids.mapNotNull { levelSave(it)?.lastCompletedRun })

    /**
     * A level's save, read at most once per context.
     *
     * [SaveRepository.load] goes to disk, and a context is built per published event and then walked
     * by every authored condition — several of which may ask about the same level. Conditions read
     * saves through here so that stays one read.
     */
    fun levelSave(levelId: String): GameSave? {
        if (levelId in loadedSaves) {
            return loadedSaves[levelId]
        }
        return saveRepository.load(levelId).also { loadedSaves[levelId] = it }
    }
}
