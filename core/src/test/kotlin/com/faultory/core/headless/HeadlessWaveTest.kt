package com.faultory.core.headless

import com.faultory.core.TestAssets
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.GameContent
import com.faultory.core.content.LevelWave
import com.faultory.core.content.VisitorCatalog
import com.faultory.core.content.VisitorDefinition
import com.faultory.core.content.VisitorGroup
import com.faultory.core.content.WaveContent
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.WaveAnnouncedEvent
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.screens.shopfloor.ShiftLifecycleController
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.ShopDoor
import com.faultory.core.shop.TileCoordinate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A shipped level with a wave added to it. */
class HeadlessWaveTest {
    private val shipped = FileSystemContentSource(TestAssets.root).load()

    private fun contentWith(vararg waves: LevelWave): GameContent {
        val level = shipped.levelCatalog.levels.first { it.id == LEVEL }
        val blueprint = shipped.blueprintFor(level)
        val door = ShopDoor("west", TileCoordinate(blueprint.floor.x, blueprint.floor.maxY), Orientation.WEST)
        return shipped.copy(
            levelCatalog = shipped.levelCatalog.copy(
                levels = shipped.levelCatalog.levels.map { if (it.id == LEVEL) it.copy(waves = waves.toList()) else it }
            ),
            blueprintsByPath = shipped.blueprintsByPath +
                (level.shopAssetPath to blueprint.copy(doors = listOf(door))),
            visitorCatalog = VisitorCatalog(listOf(VisitorDefinition("guest", "cleaner-basic", visitSeconds = 15f)))
        )
    }

    private fun wave(startSeconds: Float) = LevelWave(
        id = "wave-1",
        startSeconds = startSeconds,
        content = WaveContent.Visitors(listOf(VisitorGroup("guest", count = 3, doorId = "west")))
    )

    private fun play(content: GameContent, seed: Long): HeadlessRunReport {
        val session = HeadlessGame(content, seed).openLevel(LEVEL)
        session.buyAndPlace(PlacedShopObjectKind.MACHINE, "wheel-press", TileCoordinate(10, 5))
        session.buyAndPlace(PlacedShopObjectKind.WORKER, "anywork-1", TileCoordinate(20, 5))
        session.autoAssign()
        session.runToShiftEnd()
        return session.report()
    }

    @Test
    fun `the same seed and commands give the same report`() {
        val content = contentWith(wave(20f))

        val first = play(content, seed = 7)

        assertEquals(first, play(content, seed = 7))
        assertEquals(3L, first.counters["visitor.entered.$LEVEL"])
        assertEquals(3L, first.counters["visitor.left.$LEVEL"])
        assertEquals(3L, first.counters["visitor.reachedTarget.$LEVEL.kind.guest"])
    }

    @Test
    fun `a wave that never comes changes nothing`() {
        for (seed in 1L..5L) {
            val plain = play(shipped, seed)

            assertEquals(plain, play(contentWith(), seed))
            assertEquals(plain, play(contentWith(wave(1_000f)), seed))
            assertNull(plain.counters["wave.announced.$LEVEL"])
        }
    }

    @Test
    fun `a paused shift holds its waves back`() {
        val content = contentWith(wave(20f))
        val game = HeadlessGame(content, saveRepository = InMemorySaveRepository())
        val events = mutableListOf<GameEvent>()
        game.eventBus.subscribe { events += it }
        val session = game.openLevel(LEVEL)
        val lifecycle = ShiftLifecycleController(
            host = game,
            level = content.levelCatalog.levels.first { it.id == LEVEL },
            nextLevel = null,
            shopFloor = session.shopFloor,
            workerProfilesById = content.shopCatalog.workers.associateBy { it.id },
            initialSave = checkNotNull(game.saveRepository.load(LEVEL))
        )
        lifecycle.startShift()
        lifecycle.tick(9f)

        lifecycle.togglePause()
        lifecycle.tick(30f)
        assertTrue(events.none { it is WaveAnnouncedEvent })

        lifecycle.togglePause()
        lifecycle.tick(2f)
        assertEquals(1, events.count { it is WaveAnnouncedEvent })
    }

    private companion object {
        const val LEVEL = "wheel-works"
    }
}
