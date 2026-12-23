package com.faultory.editor.ui.map

import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.factorymap.FactoryMapScene
import com.faultory.core.factorymap.LevelStatus
import com.faultory.core.factorymap.LevelStatusResolver
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.save.ProductDeliveryStats
import com.faultory.editor.model.EditorDocument
import java.time.MonthDay

/** What the preview pretends the player did on one level. */
data class LevelResult(
    val stars: Int = 0,
    val goodProducts: Int = 0,
    val workers: Int = 0,
    val automaticProducers: Int = 0,
)

/** The player's state that the preview panel sets. The factory's metrics are the sums of [results]. */
data class MapPreviewState(
    val date: MonthDay,
    /** By level id. */
    val results: Map<String, LevelResult> = emptyMap(),
    val triggeredEncounterIds: Set<String> = emptySet(),
) {
    fun result(levelId: String): LevelResult = results[levelId] ?: LevelResult()

    fun withResult(levelId: String, change: (LevelResult) -> LevelResult): MapPreviewState =
        copy(results = results + (levelId to change(result(levelId))))

    /** The game's own scene and status rules over [document], fed from memory: nothing touches disk. */
    fun preview(document: EditorDocument): MapPreview {
        // The core evaluation recurses without end on a cycle, which only its asset loader rejects.
        document.conditionLibrary.validate()
        val levels = document.levelCatalog.levels
        val productId = document.shopCatalog.products.firstOrNull()?.id.orEmpty()
        val saves = InMemorySaveRepository(
            levels.filter { result(it.id) != LevelResult() }.associate { level ->
                val save = GameSave.forLevel(level.id, level.shopAssetPath, emptyList(), emptyList())
                level.id to save.withRun(result(level.id), productId)
            }
        )
        val context = {
            EvaluationContext(
                saveRepository = saves,
                encounterProgress = EncounterProgress(triggeredEncounterIds),
                conditionLibrary = document.conditionLibrary,
                levelIds = levels.map { it.id },
                dateSource = { date },
            )
        }
        return MapPreview(
            document = document,
            state = this,
            scene = FactoryMapScene(document.factoryMap, levels, context).also { it.open() },
            levels = LevelStatusResolver.resolve(levels, context()).levels.associateBy { it.levelId },
        )
    }

    private fun GameSave.withRun(result: LevelResult, productId: String): GameSave {
        val good = result.goodProducts
        val run = CompletedRunStats(
            completedAtEpochMillis = 0L,
            goodProductsDelivered = good,
            faultyProductsDelivered = 0,
            starsEarned = result.stars,
            passed = result.stars > 0,
            productDeliveryStats = if (good > 0) listOf(ProductDeliveryStats(productId, good)) else emptyList(),
            workers = result.workers,
            automaticProducers = result.automaticProducers,
        )
        return copy(bestStars = result.stars, lastCompletedRun = run)
    }
}

/** A running preview of [document] under [state]. */
class MapPreview(
    val document: EditorDocument,
    val state: MapPreviewState,
    val scene: FactoryMapScene,
    /** By level id. */
    val levels: Map<String, LevelStatus>,
)
