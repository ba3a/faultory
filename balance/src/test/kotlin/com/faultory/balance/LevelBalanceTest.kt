package com.faultory.balance

import com.faultory.core.content.FileSystemContentSource
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The balance targets of the four tutorial levels: a player who uses a level's lesson passes it, and
 * one who ignores the lesson mostly does not. Measured over fixed seeds, without bounded luck.
 */
class LevelBalanceTest {

    @TempDir
    lateinit var tempDir: Path

    private val levels by lazy { FileSystemContentSource(TestAssets.root).load().levelCatalog.levels }

    @Test
    fun `the lesson decides each level`() {
        RunEngine(ContentManager(TestAssets.root), ScenarioStore(tempDir), PlanStore(tempDir)).use { engine ->
            val runs = LinkedHashMap<Pair<String, String>, List<SeedResult>>()
            for (level in levels) {
                val supply = level.supplyingLevelIds.map { supplier ->
                    typicalRun(supplier, runs.getValue(supplier to LESSON))
                }
                for (bot in listOf(LESSON, BLIND)) {
                    val request = RunRequest(
                        levels = listOf(level.id),
                        player = PlayerSpec.BotSpec(bot),
                        seeds = SEEDS,
                        upstream = supply
                    )
                    runs[level.id to bot] = engine.run(request).single().seedResults
                }
            }

            val rates = runs.mapValues { (_, results) -> results.count { it.report.passed } * 100.0 / results.size }
            val table = rates.entries.joinToString("\n") { (cell, rate) ->
                val reports = runs.getValue(cell).map { it.report }
                val good = median(reports.map { it.goodProductsDelivered })
                val faulty = median(reports.map { it.faultyProductsDelivered })
                "${cell.first} ${cell.second}: pass $rate%, median good $good, median faulty $faulty"
            }
            val missed = rates.filter { (cell, rate) ->
                if (cell.second == LESSON) rate < MIN_LESSON_PASS_RATE else rate > MAX_BLIND_PASS_RATE
            }
            assertTrue(missed.isEmpty(), "balance targets missed: ${missed.keys}\n$table")
        }
    }

    /** The median passing run of [levelId], ordered by good products delivered. */
    private fun typicalRun(levelId: String, results: List<SeedResult>): UpstreamResult {
        val passing = results.map { it.report }
            .filter { it.passed }
            .sortedWith(compareBy({ it.goodProductsDelivered }, { it.seed }))
        assertTrue(passing.isNotEmpty(), "no passing run of $levelId to supply from")
        return UpstreamResult(levelId, passing[passing.size / 2].productDeliveryStats)
    }

    private fun median(values: List<Int>): Int = values.sorted()[values.size / 2]

    private companion object {
        const val LESSON = "lesson"
        const val BLIND = "lesson-blind"
        const val MIN_LESSON_PASS_RATE = 85.0
        const val MAX_BLIND_PASS_RATE = 25.0
        val SEEDS = (1L..200L).toList()
    }
}
