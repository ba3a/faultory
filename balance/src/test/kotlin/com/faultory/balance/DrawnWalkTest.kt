package com.faultory.balance

import com.faultory.balance.bot.BotRegistry
import com.faultory.core.config.GameConfig
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.headless.HeadlessGame
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.screens.shopfloor.RenderPosition
import com.faultory.core.screens.shopfloor.ShopFloorGeometry
import com.faultory.core.shop.PlacedShopObject
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Real shifts block workers, reroute them and carry them on belts in every combination, so they find
 * the jumps that a built scene does not. Spring Shop has guards, belts and crowds.
 */
class DrawnWalkTest {
    private val content = FileSystemContentSource(TestAssets.root).load()

    @Test
    fun `no worker is ever drawn jumping`() {
        val jumps = (1L..SEEDS).flatMap(::jumpsInShift)

        assertEquals(emptyList(), jumps)
    }

    private fun jumpsInShift(seed: Long): List<String> {
        val saves = InMemorySaveRepository()
        content.levelCatalog.levels.takeWhile { it.id != LEVEL }.forEach { earlier ->
            val save = GameSave.forLevel(earlier.id, earlier.id, emptyList(), emptyList(), startingCash = 0)
            saves.save(save.copy(bestStars = 1))
        }
        val session = HeadlessGame(content = content, seed = seed, saveRepository = saves).openLevel(LEVEL)
        val player = BotRegistry.create("lesson", content, seed)
        val geometry = ShopFloorGeometry(session.shopFloor)
        val drawnAt = HashMap<String, RenderPosition>()
        val jumps = mutableListOf<String>()
        var tick = 0
        while (!session.isShiftEnded && tick < MAX_TICKS) {
            if (tick++ % TICKS_PER_DECISION == 0) player.act(session)
            session.step(GameConfig.simulationStepSeconds)
            geometry.walkers.advance(GameConfig.simulationStepSeconds)
            for (worker in session.placedObjects.filterIsInstance<PlacedShopObject.Worker>()) {
                val now = geometry.renderPositionFor(worker)
                val before = drawnAt.put(worker.id, now) ?: continue
                val step = hypot(now.worldX - before.worldX, now.worldY - before.worldY)
                if (step > MAX_STEP) jumps += "seed $seed tick $tick: ${worker.id} moved $step"
            }
        }
        assertTrue(session.isShiftEnded, "seed $seed did not finish")
        return jumps
    }

    private companion object {
        const val LEVEL = "spring-shop"
        const val SEEDS = 4L
        const val TICKS_PER_DECISION = 60
        const val MAX_TICKS = 60 * 300

        /** World units a tick. The fastest guard, eased, while it also closes a gap, stays below it. */
        const val MAX_STEP = 5f
    }
}
