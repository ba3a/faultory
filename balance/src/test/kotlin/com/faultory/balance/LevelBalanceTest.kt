package com.faultory.balance

import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.MachineType
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The balance targets of every shipped level: a player who uses a level's lesson passes it, and one
 * who ignores the lesson mostly does not. On a boss level, which is one with waves, a player who
 * learns from the first wave sometimes passes too. Measured over fixed seeds, without bounded luck.
 */
class LevelBalanceTest {

    @TempDir
    lateinit var tempDir: Path

    private val levels by lazy { FileSystemContentSource(TestAssets.root).load().levelCatalog.levels }

    @Test
    fun `every level with waves has boss targets`() {
        assertEquals(emptyList(), levelsWithoutTargets(levels))

        val extra = levels.first { it.id in bossTargets }.copy(id = "new-boss")
        assertEquals(listOf("new-boss"), levelsWithoutTargets(levels + extra))
    }

    @Test
    fun `the lesson decides each level`() {
        assertEquals(emptyList(), levelsWithoutTargets(levels))
        RunEngine(ContentManager(TestAssets.root), ScenarioStore(tempDir), PlanStore(tempDir)).use { engine ->
            val runs = LinkedHashMap<Pair<String, String>, List<SeedResult>>()
            for (level in levels) {
                val supply = level.supplyingLevelIds.map { supplier ->
                    typicalRun(supplier, runs.getValue(supplier to LESSON))
                }
                for (bot in targetsOf(level.id).keys) {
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
            val missed = rates.filter { (cell, rate) -> rate !in targetsOf(cell.first).getValue(cell.second) }
            assertTrue(missed.isEmpty(), "balance targets missed: ${missed.keys}\n$table")
        }
    }

    @Test
    fun `against an inspector, a shop without QA and without a leaky barrel loses`() {
        RunEngine(ContentManager(TestAssets.root), ScenarioStore(tempDir), PlanStore(tempDir)).use { engine ->
            val shipped = FileSystemContentSource(TestAssets.root).load()
            val gates = shipped.shopCatalog.machines.filter { it.type == MachineType.QA }.map { it.id }.toSet()
            val withoutQa = shipped.copy(
                levelCatalog = shipped.levelCatalog.copy(
                    levels = levels.map { it.copy(availableMachineIds = it.availableMachineIds - gates) }
                )
            )
            val results = engine.runCells(
                scenarioId = "no-qa",
                content = withoutQa,
                levels = listOf(INSPECTED),
                player = PlayerSpec.BotSpec(BLIND),
                seeds = SEEDS
            ).single().seedResults

            val rate = results.count { it.report.passed } * 100.0 / results.size
            val good = median(results.map { it.report.goodProductsDelivered })
            val faulty = median(results.map { it.report.faultyProductsDelivered })
            assertTrue(good > 0, "nothing was produced")
            assertTrue(rate <= 10.0, "pass $rate%, median good $good, median faulty $faulty")
        }
    }

    private fun levelsWithoutTargets(levels: List<LevelDefinition>): List<String> =
        levels.filter { it.waves.isNotEmpty() && it.id !in bossTargets }.map { it.id }

    /** The pass rates, in percent, that each measured style may have on [levelId]. */
    private fun targetsOf(levelId: String): Map<String, ClosedRange<Double>> = bossTargets[levelId] ?: plainTargets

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
        const val FIRST_TIMER = "first-timer"
        const val BLIND = "lesson-blind"
        const val INSPECTED = "safety-audit"
        val plainTargets = mapOf(LESSON to 85.0..100.0, BLIND to 0.0..25.0)

        /** By level id: a level with waves is balanced only when it has a row here. */
        val bossTargets = mapOf(
            "cat-visit" to mapOf(LESSON to 85.0..100.0, FIRST_TIMER to 65.0..75.0, BLIND to 0.0..25.0),
            "office-party" to mapOf(LESSON to 85.0..100.0, FIRST_TIMER to 25.0..35.0, BLIND to 0.0..10.0),
            INSPECTED to mapOf(LESSON to 85.0..100.0, FIRST_TIMER to 25.0..35.0, BLIND to 0.0..10.0),
            "agent-visit" to mapOf(LESSON to 85.0..100.0, FIRST_TIMER to 25.0..35.0, BLIND to 0.0..10.0),
            "system-update" to mapOf(LESSON to 85.0..100.0, FIRST_TIMER to 25.0..35.0, BLIND to 0.0..10.0),
            "protest-day" to mapOf(LESSON to 85.0..100.0, FIRST_TIMER to 25.0..35.0, BLIND to 0.0..10.0)
        )
        val SEEDS = (1L..200L).toList()
    }
}
