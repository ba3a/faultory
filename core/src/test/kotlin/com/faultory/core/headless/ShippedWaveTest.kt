package com.faultory.core.headless

import com.faultory.core.TestAssets
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.WaveContent
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.PurchaseResult
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.TileCoordinate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every shipped level with waves plays the same shift again, and saves and loads in the middle of each wave. */
class ShippedWaveTest {
    private val content = FileSystemContentSource(TestAssets.root).load()
    private val levels = content.levelCatalog.levels.filter { it.waves.isNotEmpty() }

    /** Buys whatever the level offers, one of each a pass, wherever it fits beside the belts. */
    private fun open(level: LevelDefinition): HeadlessLevelSession {
        val session = HeadlessGame(content, SEED).openLevel(level.id)
        val grid = session.shopFloor.grid
        val sites = grid.orderedBeltPaths.flatten()
            .filterIndexed { index, _ -> index % SPACING == 0 }
            .flatMap { belt -> listOf(TileCoordinate(belt.x, belt.y + 1), TileCoordinate(belt.x, belt.y - 2)) }
            .toMutableList()
        repeat(PASSES) {
            for (offer in session.offers()) {
                val isWorker = offer.kind == PlacedShopObjectKind.WORKER
                val tiles = if (isWorker) sites.asReversed() else sites
                tiles.firstOrNull { session.buyAndPlace(offer.kind, offer.catalogId, it) is PurchaseResult.Success }
                    ?.let(sites::remove)
            }
        }
        session.autoAssign()
        session.startShift()
        return session
    }

    @Test
    fun `the boss levels are the levels with waves`() = assertEquals(
        listOf("cat-visit", "office-party", "safety-audit", "agent-visit", "system-update", "protest-day"),
        levels.map { it.id }
    )

    @Test
    fun `the same seed gives the same report`() {
        for (level in levels) {
            val reports = List(2) { open(level).apply { runToShiftEnd() }.report() }
            assertEquals(reports[0], reports[1])
            val disturbance = when (level.waves.first().content) {
                is WaveContent.Visitors -> "visitor.entered"
                is WaveContent.MachineUpdate -> "machine.updateStarted"
            }
            assertTrue(reports[0].counters.getValue("$disturbance.${level.id}") > 0L)
        }
    }

    @Test
    fun `a save in the middle of each wave loads to an equal floor`() {
        val json = FaultoryJson.instance
        for (level in levels) {
            val session = open(level)
            for (wave in level.waves.sortedBy { it.startSeconds }) {
                session.step(wave.startSeconds + INTO_WAVE_SECONDS - session.elapsedSeconds)
                val taken = persisted(session.shopFloor.snapshot())
                when (wave.content) {
                    is WaveContent.Visitors ->
                        assertTrue(taken.visitors.visitors.isNotEmpty(), "nobody of '${wave.id}' is on the floor")
                    is WaveContent.MachineUpdate ->
                        assertEquals(listOf(wave.id), taken.machineUpdates.map { it.waveId })
                }
                val saved = json.decodeFromString(
                    ShopFloorSnapshot.serializer(),
                    json.encodeToString(ShopFloorSnapshot.serializer(), taken)
                )
                val saves = InMemorySaveRepository()
                val fresh = GameSave.forLevel(level.id, content.blueprintFor(level).id, emptyList(), emptyList())
                saves.save(fresh.copy(activeShift = fresh.activeShift.copy(floor = saved)))

                val loaded = HeadlessGame(content, SEED, saves).openLevel(level.id).shopFloor.snapshot()

                assertEquals(taken, persisted(loaded), "'${wave.id}' of ${level.id}")
            }
        }
    }

    private fun persisted(snapshot: ShopFloorSnapshot) =
        snapshot.copy(workerAnimationStates = emptyMap(), workerReplanStates = emptyMap())

    private companion object {
        const val SEED = 11L
        const val PASSES = 3
        const val SPACING = 4
        const val INTO_WAVE_SECONDS = 4f
    }
}
