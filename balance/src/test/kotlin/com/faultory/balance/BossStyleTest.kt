package com.faultory.balance

import com.faultory.balance.bot.BotRegistry
import com.faultory.core.content.FaultyProductStrategy
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.MachineType
import com.faultory.core.content.WorkerRole
import com.faultory.core.headless.HeadlessGame
import com.faultory.core.headless.HeadlessLevelSession
import com.faultory.core.headless.HeadlessRunReport
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.manhattanDistanceTo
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
    private val operatedProducers = content.shopCatalog.machines
        .filter { it.type == MachineType.PRODUCER && it.requiresOperator() }
        .map { it.id }.toSet()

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
            val dressed = dressedIds(session)
            player.act(session)
            session.placedObjects.filter { it.id in hiredIds(session) - before }
                .mapTo(purchases) { Purchase(session.elapsedSeconds, it.catalogId) }
            (dressedIds(session) - dressed).mapTo(purchases) { Purchase(session.elapsedSeconds, COSTUME) }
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

    private fun dressedIds(session: HeadlessLevelSession): Set<String> = session.placedObjects
        .filter { it is PlacedShopObject.Worker && it.costumeId == COSTUME }
        .mapTo(LinkedHashSet()) { it.id }

    private fun counters(shift: Shift): List<Purchase> =
        shift.purchases.filter {
            it.catalogId in counterItems || it.catalogId == COSTUME || isGuard(it) || isOperatedAmidUpdates(it, shift)
        }

    /** Where updates come, a producer with an operator is the counter; elsewhere it is part of the plan. */
    private fun isOperatedAmidUpdates(purchase: Purchase, shift: Shift): Boolean =
        shift.report.levelId == UPDATE && purchase.catalogId in operatedProducers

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
        // Against an inspector the counter is the gate itself, which has a test of its own.
        for (level in bossLevels.filter { it.id != INSPECTED }) {
            val counters = counters(play("lesson", level.id, seed = 1L))
            assertEquals(1, counters.map { it.catalogId }.distinct().size)
            assertTrue(counters.count { it.second < level.waves.minOf { wave -> wave.startSeconds } } > 0, "$counters")
        }
        for (level in bossLevels) assertEquals(emptyList(), counters(play("lesson-blind", level.id, seed = 1L)))
    }

    @Test
    fun `against agents lesson dresses every operator and a first-timer one drawn operator`() {
        fun operators(bot: String, seed: Long) = play(bot, "agent-visit", seed).floors.last()
            .filterIsInstance<PlacedShopObject.Worker>()
            .filter { !it.isSpawned && it.assignedMachineId != null }

        assertTrue(operators("lesson", seed = 1L).all { it.costumeId == COSTUME })
        val drawn = (1L..6L).map { seed -> operators("first-timer", seed).single { it.costumeId == COSTUME }.id }
        assertTrue(drawn.distinct().size > 1, "$drawn")
    }

    @Test
    fun `against protesters every style repairs, and the counter is a scrap robot near the doors`() {
        val doors = content.blueprintFor(content.levelCatalog.levels.single { it.id == PROTEST }).doors.map { it.tile }
        for ((bot, robots) in mapOf("lesson" to 28..28, "first-timer" to 1..1, "lesson-blind" to 0..0)) {
            val shift = play(bot, PROTEST, seed = 1L)
            assertTrue(shift.report.counters.getValue("machine.repairStarted.$PROTEST") > 0, bot)
            val placed = shift.floors.last().filter { it.catalogId in counterItems }
            assertTrue(placed.size in robots && placed.all { it.catalogId == "scrap-robot" }, "$bot: $placed")
            assertTrue(placed.all { robot -> doors.any { it.manhattanDistanceTo(robot.position) <= 11 } }, "$placed")
        }
    }

    @Test
    fun `against updates every style buys the same automatic machines, and the counter is people`() {
        fun count(shift: Shift, ids: Set<String>) = shift.floors.last().count { it.catalogId in ids }
        for ((bot, operated) in mapOf("lesson" to 3, "first-timer" to 1, "lesson-blind" to 0)) {
            val shift = play(bot, UPDATE, seed = 1L)
            assertEquals(operated, count(shift, operatedProducers), bot)
            assertEquals(operated, shift.floors.last().count { it is PlacedShopObject.Worker }, bot)
            assertEquals(8, count(shift, setOf("auto-wheel-press")), bot)
            assertEquals(1, count(shift, gates), bot)
        }
    }

    @Test
    fun `every style uses machine QA`() {
        for (level in bossLevels) for (bot in listOf("lesson", "first-timer", "lesson-blind")) {
            assertTrue(play(bot, level.id, seed = 1L).purchases.any { it.catalogId in gates }, "$bot on ${level.id}")
        }
    }

    @Test
    fun `against an inspector only lesson has QA that keeps faulty products off the floor, and no barrel`() {
        for (bot in listOf("lesson", "first-timer", "lesson-blind")) for (seed in 1L..3L) {
            val shift = play(bot, INSPECTED, seed)
            val strategies = shift.floors.flatten().distinctBy { it.id }.mapNotNull(::qaStrategyOf)
            assertTrue(strategies.isNotEmpty(), "$bot has no QA")
            val isUntidy = strategies.map { it == FaultyProductStrategy.PUT_ON_FREE_TILE }.distinct()
            assertEquals(listOf(bot != "lesson"), isUntidy, "$bot: $strategies")
            val barrels = if (bot == "first-timer") listOf("leaky-barrel") else emptyList()
            assertEquals(barrels, counters(shift).map { it.catalogId })
        }
    }

    /** What the QA machine or the worker at a QA post does with a faulty product; null for anything else. */
    private fun qaStrategyOf(unit: PlacedShopObject): FaultyProductStrategy? = when (unit) {
        is PlacedShopObject.Machine ->
            content.shopCatalog.machines.single { it.id == unit.catalogId }.qaProfile?.faultyProductStrategy
        is PlacedShopObject.Worker -> content.shopCatalog.workers.single { it.id == unit.catalogId }
            .takeIf { unit.qaPostTile != null }
            ?.profileFor(WorkerRole.QA)?.faultyProductStrategy
    }

    @Test
    fun `without waves a first-timer plays like lesson`() {
        val plain = content.levelCatalog.levels.first { it.waves.isEmpty() }.id
        assertEquals(play("lesson", plain, seed = 1L).report, play("first-timer", plain, seed = 1L).report)
    }

    private companion object {
        const val REACTION_SECONDS = 20f
        const val INSPECTED = "safety-audit"
        const val COSTUME = "robot-costume"
        const val PROTEST = "protest-day"
        const val UPDATE = "system-update"
    }
}
