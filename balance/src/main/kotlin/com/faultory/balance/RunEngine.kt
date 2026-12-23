package com.faultory.balance

import com.faultory.balance.bot.BotRegistry
import com.faultory.core.content.GameContent
import com.faultory.core.content.LevelDefinition
import com.faultory.core.headless.HeadlessGame
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemoryEncounterProgressRepository
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.save.ProductDeliveryStats
import com.faultory.core.save.SaveRepository
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

data class RunRequest(
    val scenarios: List<String> = listOf("baseline"),
    val levels: List<String>? = null,
    val player: PlayerSpec,
    val seedCount: Int = com.faultory.balance.tool.DEFAULT_SEEDS,
    val seeds: List<Long>? = null,
    val baseSeed: Long = 1L,
    val metrics: List<String> = emptyList(),
    val strict: Boolean = false,
    /** Finished runs of supplying levels, which the played level finds in the player's saves. */
    val upstream: List<UpstreamResult> = emptyList()
)

/** What a finished run of [levelId] delivered. */
data class UpstreamResult(
    val levelId: String,
    val productDeliveryStats: List<ProductDeliveryStats>
)

/**
 * Runs headless shifts and aggregates results. Each shift runs in its own [HeadlessGame] with
 * in-memory persistence — isolation analogous to [com.faultory.core.capture].
 *
 * Results are cached by `(contentHash, levelId, playerLabel, seed)`. A run that widens `seeds` only
 * pays for the new seeds.
 */
class RunEngine(
    private val cm: ContentManager,
    private val store: ScenarioStore,
    private val planStore: PlanStore
) : AutoCloseable {

    private val cache = ConcurrentHashMap<String, SeedResult>()
    private val executor = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors())

    fun run(req: RunRequest): List<CellResult> {
        val seedList = req.seeds ?: (0 until req.seedCount).map { req.baseSeed + it }

        val results = mutableListOf<CellResult>()

        for (scenarioId in req.scenarios) {
            val scenario = store.get(scenarioId)
            val content = cm.tunedContent(scenario)
            val contentHash = cm.contentHash(content)

            val levelIds = req.levels ?: content.levelCatalog.levels.map { it.id }

            val baselineContent = if (scenarioId != ScenarioStore.BASELINE_ID)
                cm.tunedContent(store.get(ScenarioStore.BASELINE_ID))
            else
                null
            val baselineHash = baselineContent?.let { cm.contentHash(it) }

            for (levelId in levelIds) {
                val level = content.levelCatalog.levels.firstOrNull { it.id == levelId }
                    ?: continue

                val playerLabel = req.player.label()

                val seedResults = runCell(content, contentHash, level, req.player, seedList, req.upstream)

                val baselineResults = if (baselineContent != null && baselineHash != null) {
                    runCell(baselineContent, baselineHash, level, req.player, seedList, req.upstream)
                } else null

                val key = CellKey(scenarioId, levelId, playerLabel)
                val aggregated = Aggregator.aggregate(key, seedResults, baselineResults, req.metrics)
                results += CellResult(key, aggregated, seedResults)
            }
        }
        return results
    }

    private fun runCell(
        content: GameContent,
        contentHash: String,
        level: LevelDefinition,
        playerSpec: PlayerSpec,
        seeds: List<Long>,
        upstream: List<UpstreamResult> = emptyList()
    ): List<SeedResult> {
        val playerLabel = playerSpec.label()

        val futures = seeds.map { seed ->
            val cacheKey =
                "$contentHash:${level.id}:$playerLabel@${playerSpec.decisionIntervalSeconds}:$seed:$upstream"
            executor.submit<SeedResult> {
                cache.computeIfAbsent(cacheKey) {
                    runOneSeed(content, level, playerSpec, seed, upstream)
                }
            }
        }

        return futures.map { it.get() }
    }

    private fun runOneSeed(
        content: GameContent,
        level: LevelDefinition,
        playerSpec: PlayerSpec,
        seed: Long,
        upstream: List<UpstreamResult>
    ): SeedResult {
        val game = HeadlessGame(
            content = content,
            seed = seed,
            saveRepository = savesFor(content, level, upstream),
            encounterProgressRepository = InMemoryEncounterProgressRepository()
        )

        val session = game.openLevel(level.id)
        val player = buildPlayer(playerSpec, content, seed)
        val interval = playerSpec.decisionIntervalSeconds

        var prepSeconds = 0f
        while (!session.isShiftEnded) {
            player.act(session)
            // A player who builds no producer would otherwise stay in prep for ever.
            if (prepSeconds >= PREP_LIMIT_SECONDS) session.startShift()
            prepSeconds += interval
            session.step(interval)
        }

        val report = session.report()
        val failures = when (player) {
            is PlanPlayer -> player.failures.map { f ->
                "seed $seed t=${f.elapsedSeconds.toInt()} ${f.reason}"
            }
            else -> emptyList()
        }

        return SeedResult(report = report, playerFailures = failures)
    }

    /**
     * The saves of a player who reaches [level] for the first time: one star on every earlier level,
     * which is what unlocks its items, and the [upstream] deliveries that feed its belts.
     */
    private fun savesFor(
        content: GameContent,
        level: LevelDefinition,
        upstream: List<UpstreamResult>
    ): SaveRepository {
        val saves = InMemorySaveRepository()
        fun save(levelId: String) = saves.load(levelId) ?: GameSave.forLevel(
            slotId = levelId,
            shopId = levelId,
            unlockedWorkerIds = emptyList(),
            unlockedMachineIds = emptyList(),
            startingCash = 0
        )
        content.levelCatalog.levels
            .takeWhile { it.id != level.id }
            .forEach { saves.save(save(it.id).copy(bestStars = 1)) }
        upstream.forEach { result ->
            val good = result.productDeliveryStats.sumOf { it.goodCount }
            val run = CompletedRunStats(
                completedAtEpochMillis = 0,
                goodProductsDelivered = good,
                faultyProductsDelivered = result.productDeliveryStats.sumOf { it.totalCount } - good,
                starsEarned = 1,
                passed = true,
                productDeliveryStats = result.productDeliveryStats
            )
            saves.save(save(result.levelId).copy(bestStars = 1, lastCompletedRun = run))
        }
        return saves
    }

    private fun buildPlayer(spec: PlayerSpec, content: GameContent, seed: Long): ShiftPlayer = when (spec) {
        is PlayerSpec.StoredPlanSpec -> PlanPlayer(planStore.get(spec.planName).plan)
        is PlayerSpec.InlinePlanSpec -> PlanPlayer(spec.plan)
        is PlayerSpec.BotSpec -> BotRegistry.create(spec.botName, content, seed)
    }

    /**
     * Runs headless shifts for a specific [content] without going through [store]. Used by `sweep`
     * and `compare` which create transient content not registered as scenarios.
     *
     * [baselineContent] is passed to [Aggregator.aggregate] for `vsBaseline`; pass `null` to omit it.
     */
    fun runCells(
        scenarioId: String,
        content: GameContent,
        levels: List<String>?,
        player: PlayerSpec,
        seeds: List<Long>,
        metrics: List<String> = emptyList(),
        baselineContent: GameContent? = null
    ): List<CellResult> {
        val contentHash = cm.contentHash(content)
        val baselineHash = baselineContent?.let { cm.contentHash(it) }
        val levelIds = levels ?: content.levelCatalog.levels.map { it.id }
        val results = mutableListOf<CellResult>()
        for (levelId in levelIds) {
            val level = content.levelCatalog.levels.firstOrNull { it.id == levelId } ?: continue
            val seedResults = runCell(content, contentHash, level, player, seeds)
            val baselineResults = if (baselineContent != null && baselineHash != null) {
                runCell(baselineContent, baselineHash, level, player, seeds)
            } else null
            val key = CellKey(scenarioId, levelId, player.label())
            val aggregated = Aggregator.aggregate(key, seedResults, baselineResults, metrics)
            results += CellResult(key, aggregated, seedResults)
        }
        return results
    }

    override fun close() { executor.shutdown() }

    fun cacheSize(): Int = cache.size

    private companion object {
        const val PREP_LIMIT_SECONDS = 30f
    }
}

data class CellResult(
    val key: CellKey,
    val aggregated: kotlinx.serialization.json.JsonObject,
    val seedResults: List<SeedResult>
)
