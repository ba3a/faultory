package com.faultory.balance

import com.faultory.balance.bot.BotRegistry
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.MachineType
import com.faultory.core.content.WorkerRole
import com.faultory.core.headless.HeadlessGame
import com.faultory.core.headless.HeadlessLevelSession
import com.faultory.core.headless.HeadlessRunReport
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.shop.PlacedShopObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** How the three lesson styles play every shipped level with waves. */
class BossStyleTest {
    private val content = FileSystemContentSource(TestAssets.root).load()
    private val bossLevels = content.levelCatalog.levels.filter { it.waves.isNotEmpty() }
    private val counterItems = machineIds(MachineType.FIXTURE)
    private val gates = machineIds(MachineType.QA)

    /** What a style bought, and when. */
    private data class Purchase(val second: Float, val catalogId: String)

    /** [floors] holds everything placed, second by second. */
    private class Shift(
        val report: HeadlessRunReport,
        val purchases: List<Purchase>,
        val floors: List<List<PlacedShopObject>>
    )

    private fun machineIds(type: MachineType): Set<String> =
        content.shopCatalog.machines.filter { it.type == type }.map { it.id }.toSet()

    private fun play(bot: String, levelId: String, seed: Long): Shift {
        val session = HeadlessGame(content, seed, savesBefore(levelId)).openLevel(levelId)
        val player = BotRegistry.create(bot, content, seed)
        val purchases = mutableListOf<Purchase>()
        val floors = mutableListOf<List<PlacedShopObject>>()
        while (!session.isShiftEnded) {
            val before = hiredIds(session)
            player.act(session)
            session.placedObjects.filter { it.id in hiredIds(session) - before }
                .mapTo(purchases) { Purchase(session.elapsedSeconds, it.catalogId) }
            session.step(1f)
            floors += session.placedObjects.map { it.detached() }
        }
        return Shift(session.report(), purchases, floors)
    }

    /** One star on every earlier level, which is what puts the counters on sale. */
    private fun savesBefore(levelId: String) = InMemorySaveRepository().apply {
        content.levelCatalog.levels.map { it.id }.takeWhile { it != levelId }.forEach { id ->
            save(GameSave.forLevel(id, id, emptyList(), emptyList(), startingCash = 0).copy(bestStars = 1))
        }
    }

    private fun hiredIds(session: HeadlessLevelSession): Set<String> = session.placedObjects
        .filterNot { it is PlacedShopObject.Worker && it.isSpawned }
        .mapTo(LinkedHashSet()) { it.id }

    private fun counters(shift: Shift): List<Purchase> =
        shift.purchases.filter { it.catalogId in counterItems || isGuard(it) }

    private fun isGuard(purchase: Purchase): Boolean = content.shopCatalog.workers
        .firstOrNull { it.id == purchase.catalogId }?.profileFor(WorkerRole.SECURITY) != null

    @Test
    fun `a first-timer plays the same shift again, blind until it buys one counter`() {
        for (level in bossLevels) for (seed in 1L..3L) {
            val shift = play("first-timer", level.id, seed)
            val again = play("first-timer", level.id, seed)
            assertEquals(shift.report, again.report)
            assertEquals(shift.floors, again.floors)

            val bought = counters(shift).single()
            val firstWave = level.waves.minOf { it.startSeconds }
            assertTrue(bought.second >= firstWave + REACTION_SECONDS, "$bought")
            val blind = play("lesson-blind", level.id, seed)
            val alike = shift.floors.zip(blind.floors).takeWhile { (own, other) -> own == other }.size
            assertTrue(alike >= bought.second.toInt() - 1, "alike for $alike s, bought at ${bought.second}")
            assertNotEquals(shift.floors, blind.floors)
        }
    }

    @Test
    fun `lesson has one kind of counter before the first wave and lesson-blind has none`() {
        for (level in bossLevels) {
            val counters = counters(play("lesson", level.id, seed = 1L))
            assertEquals(1, counters.map { it.catalogId }.distinct().size)
            assertTrue(counters.count { it.second < level.waves.minOf { wave -> wave.startSeconds } } > 0, "$counters")
            assertEquals(emptyList(), counters(play("lesson-blind", level.id, seed = 1L)))
        }
    }

    @Test
    fun `every style uses machine QA`() {
        for (level in bossLevels) for (bot in listOf("lesson", "first-timer", "lesson-blind")) {
            assertTrue(play(bot, level.id, seed = 1L).purchases.any { it.catalogId in gates }, "$bot on ${level.id}")
        }
    }

    @Test
    fun `without waves a first-timer plays like lesson`() {
        val plain = content.levelCatalog.levels.first { it.waves.isEmpty() }.id
        assertEquals(play("lesson", plain, seed = 1L).report, play("first-timer", plain, seed = 1L).report)
    }

    private companion object {
        const val REACTION_SECONDS = 20f
    }
}
