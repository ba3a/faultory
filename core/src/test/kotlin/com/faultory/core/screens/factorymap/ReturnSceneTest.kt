package com.faultory.core.screens.factorymap

import com.badlogic.gdx.files.FileHandle
import com.faultory.core.factorymap.ReturnSceneTiming
import com.faultory.core.save.InMemoryMapProgressRepository
import com.faultory.core.save.LocalMapProgressRepository
import com.faultory.core.save.MapProgress
import com.faultory.core.save.MapSeenState
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReturnSceneTest {
    private val root = Files.createTempDirectory("return-scene").toFile()
    private val before = MapSeenState(stars = mapOf("a" to 1), unlockedLevelIds = setOf("a", "b"))
    private val after = MapSeenState(
        stars = mapOf("a" to 3, "b" to 2),
        startedBeltIds = setOf("from-a", "from-b"),
        unlockedLevelIds = setOf("a", "b", "c", "d")
    )
    private val suppliers = mapOf("from-a" to "a", "from-b" to "b")

    private val stage = object : ReturnStage {
        val moves = mutableListOf<Pair<String, Float>>()
        var held = emptySet<String>()

        override fun moveCameraTo(levelId: String, seconds: Float) {
            moves += levelId to seconds
        }

        override fun holdBelts(beltIds: Set<String>) {
            held = beltIds
        }
    }

    @AfterTest
    fun deleteRoot() {
        root.deleteRecursively()
    }

    /** A repository as a fresh start of the game builds it. */
    private fun repository() = LocalMapProgressRepository(root.path) {
        FileHandle(File(LocalMapProgressRepository.pathIn(root.path)))
    }

    private fun see(now: MapSeenState, finished: String? = "a", next: String? = "d") =
        seeMap(repository(), now, finished, next, suppliers)

    private fun script() = ReturnScript("a", starsBefore = 1, stars = 3, beltIds = setOf("from-a"), "d")

    private fun playing() = ReturnScene(stage, ReturnSceneTiming()).apply { start(script()) }

    @Test
    fun `the first visit shows the state without a scene, and remembers it`() {
        assertNull(see(after))

        assertEquals(after, repository().load().seen)
    }

    @Test
    fun `the scene plays once after a change, and never again after a restart`() {
        see(before)

        assertNotNull(see(after))

        assertNull(see(after))
    }

    @Test
    fun `an unchanged map plays nothing`() {
        see(before)

        assertNull(see(before))
    }

    @Test
    fun `seeing the map keeps the visit number`() {
        val progress = InMemoryMapProgressRepository(MapProgress(visitNumber = 4L))

        seeMap(progress, before, "a", null, suppliers)

        assertEquals(MapProgress(visitNumber = 4L, seen = before), progress.load())
    }

    @Test
    fun `with several changes the scene covers the last finished level only`() {
        see(before)

        assertEquals(script(), see(after))
    }

    @Test
    fun `without a recommended successor the first newly unlocked level is shown`() {
        see(before)

        assertEquals("c", see(after, next = null)?.unlockedLevelId)
    }

    @Test
    fun `a change without a finished level shows in place`() {
        see(before)

        assertNull(see(after, finished = null))
        assertEquals(after, repository().load().seen)
    }

    @Test
    fun `stars appear one by one, then the belt runs, then the new building unlocks`() {
        val scene = playing()
        val finished = card("a").copy(stars = 3)
        val unlocked = card("d")

        assertEquals("a", stage.moves.single().first)
        assertEquals(setOf("from-a"), stage.held)
        assertEquals(1, scene.shown(finished).stars)
        assertTrue(scene.shown(unlocked).isLocked)

        scene.update(0.9f)
        assertEquals(2, scene.shown(finished).stars)
        scene.update(0.4f)
        assertEquals(3, scene.shown(finished).stars)
        assertEquals(setOf("from-a"), stage.held)

        scene.update(0.7f)
        assertEquals(emptySet(), stage.held)
        assertEquals(1, stage.moves.size)

        scene.update(0.6f)
        assertEquals("d", stage.moves.last().first)
        assertTrue(stage.moves.last().second > 0f)
        assertNull(scene.unlockProgress("d"))
        assertTrue(scene.shown(unlocked).isLocked)

        scene.update(1.2f)
        assertFalse(scene.shown(unlocked).isLocked)
        val progress = requireNotNull(scene.unlockProgress("d"))
        assertTrue(progress > 0f && progress < 1f)

        scene.update(1f)
        assertFalse(scene.isPlaying)
        assertNull(scene.unlockProgress("d"))
    }

    @Test
    fun `the whole scene lasts about four seconds`() {
        val scene = playing()
        var seconds = 0f

        while (scene.isPlaying) {
            scene.update(FRAME)
            seconds += FRAME
        }

        assertTrue(seconds in 3.5f..4.5f, "$seconds")
    }

    @Test
    fun `the default timing is the authored one of the shipped scene`() {
        assertEquals(
            ReturnSceneTiming(
                moveSeconds = 0.8f,
                starSeconds = 0.35f,
                beltSeconds = 0.6f,
                unlockSeconds = 1f,
                holdSeconds = 0.6f
            ),
            ReturnSceneTiming()
        )
    }

    @Test
    fun `authored timing sets every step of the scene`() {
        val timing = ReturnSceneTiming(
            moveSeconds = 2f,
            starSeconds = 1f,
            beltSeconds = 3f,
            unlockSeconds = 4f,
            holdSeconds = 5f
        )
        val scene = ReturnScene(stage, timing).apply { start(script()) }

        assertEquals("a" to 2f, stage.moves.single())
        scene.update(2.5f)
        assertEquals(2, scene.shown(card("a").copy(stars = 3)).stars)
        scene.update(1f)
        assertEquals(3, scene.shown(card("a").copy(stars = 3)).stars)
        assertEquals(setOf("from-a"), stage.held)
        scene.update(1f)
        assertEquals(emptySet(), stage.held)
        assertEquals(1, stage.moves.size)
        scene.update(3f)
        assertEquals("d" to 2f, stage.moves.last())
        scene.update(4f)
        assertEquals(0.625f, scene.unlockProgress("d"))
        scene.update(2.5f)
        assertFalse(scene.isPlaying)

        val nothingUnlocks = ReturnScene(stage, timing).apply { start(script().copy(unlockedLevelId = null)) }
        nothingUnlocks.update(11.9f)
        assertTrue(nothingUnlocks.isPlaying)
        nothingUnlocks.update(0.2f)
        assertFalse(nothingUnlocks.isPlaying)
    }

    @Test
    fun `a skip reaches the final state at once`() {
        val scene = playing()

        assertTrue(scene.skip())

        assertFalse(scene.isPlaying)
        assertEquals(emptySet(), stage.held)
        assertEquals("d" to 0f, stage.moves.last())
        assertEquals(3, scene.shown(card("a").copy(stars = 3)).stars)
        assertFalse(scene.shown(card("d")).isLocked)
        assertNull(scene.unlockProgress("d"))
        assertFalse(scene.skip())
    }

    @Test
    fun `a scene with nothing to unlock ends on the finished building`() {
        val scene = ReturnScene(stage, ReturnSceneTiming()).apply { start(script().copy(unlockedLevelId = null)) }

        scene.update(10f)

        assertFalse(scene.isPlaying)
        assertEquals("a" to 0f, stage.moves.last())
        assertEquals(emptySet(), stage.held)
    }

    private companion object {
        const val FRAME = 1f / 60f
    }
}
