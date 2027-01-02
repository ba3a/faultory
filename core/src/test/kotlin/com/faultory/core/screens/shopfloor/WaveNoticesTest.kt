package com.faultory.core.screens.shopfloor

import com.faultory.core.TestAssets
import com.faultory.core.capture.ChromePreset
import com.faultory.core.config.GameConfig
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.LevelWave
import com.faultory.core.content.WaveContent
import com.faultory.core.headless.GUEST_DOOR
import com.faultory.core.headless.HeadlessGame
import com.faultory.core.headless.guestWave
import com.faultory.core.headless.withWaves
import com.faultory.core.i18n.useShippedTexts
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.screens.worldview.AllVisible
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WaveNoticesTest {
    @BeforeTest
    fun setUp() = useShippedTexts()

    private val shipped = FileSystemContentSource(TestAssets.root).load()

    private class Rig(val lifecycle: ShiftLifecycleController, val notices: WaveNotices) {
        fun run(seconds: Int) = repeat(seconds) { lifecycle.tick(1f) }

        fun shown() = Triple(notices.list() != null, notices.banner() != null, notices.litDoorIds())
    }

    private fun rig(vararg waves: LevelWave, visibility: ChromeVisibility = AllVisible): Rig {
        val content = shipped.withWaves(LEVEL, *waves)
        val game = HeadlessGame(content, saveRepository = InMemorySaveRepository())
        val floor = game.openLevel(LEVEL).shopFloor
        val level = content.levelCatalog.levels.first { it.id == LEVEL }
        val lifecycle = ShiftLifecycleController(
            host = game,
            level = level,
            nextLevel = null,
            shopFloor = floor,
            workerProfilesById = content.shopCatalog.workers.associateBy { it.id },
            initialSave = checkNotNull(game.saveRepository.load(LEVEL))
        )
        val notices = WaveNotices(level.waves, content.visitorCatalog, floor, lifecycle, visibility) { _, _ -> 16f }
        return Rig(lifecycle, notices)
    }

    @Test
    fun `prep lists every wave by time, with who comes and how many`() {
        val rig = rig(guestWave(75f, count = 3, id = "late"), guestWave(20f))

        val list = assertNotNull(rig.notices.list())

        assertEquals(
            listOf("What to expect", "After 0:20: Cleaner x1", "After 1:15: Cleaner x3"),
            list.rows.map { it.text }
        )
        assertTrue(list.box.y + list.box.height < GameConfig.virtualHeight - GameConfig.hudHeight)
        assertTrue(list.rows.all { it.top <= list.box.y + list.box.height && it.top - 16f >= list.box.y })
        assertEquals(Triple(true, false, emptySet()), rig.shown())
    }

    @Test
    fun `the banner and the door light last from the announcement to the start`() {
        val rig = rig(guestWave(20f, count = 2))
        rig.lifecycle.startShift()

        rig.run(9)
        assertEquals(Triple(false, false, emptySet()), rig.shown())

        rig.run(2)
        assertEquals(Triple(false, true, setOf(GUEST_DOOR)), rig.shown())
        assertEquals(listOf("On the way: Cleaner x2"), rig.notices.banner()?.rows?.map { it.text })

        rig.run(8)
        assertEquals(Triple(false, true, setOf(GUEST_DOOR)), rig.shown())
        rig.run(2)
        assertEquals(Triple(false, false, emptySet()), rig.shown())
    }

    @Test
    fun `an update is listed and announced, and lights no door`() {
        val rig = rig(guestWave(75f), LevelWave("update", 20f, content = WaveContent.MachineUpdate()))

        assertEquals(
            listOf("What to expect", "After 0:20: Machine update", "After 1:15: Cleaner x1"),
            rig.notices.list()?.rows?.map { it.text }
        )
        rig.lifecycle.startShift()
        rig.run(11)
        assertEquals(listOf("On the way: Machine update"), rig.notices.banner()?.rows?.map { it.text })
        assertEquals(emptySet(), rig.notices.litDoorIds())
        rig.run(10)
        assertNull(rig.notices.banner())
    }

    @Test
    fun `a level without waves shows nothing`() {
        val rig = rig()
        assertEquals(Triple(false, false, emptySet()), rig.shown())

        rig.lifecycle.startShift()
        rig.run(15)

        assertEquals(Triple(false, false, emptySet()), rig.shown())
    }

    @Test
    fun `each part hides through its own element`() {
        val parts = listOf(ChromeElement.WAVE_LIST, ChromeElement.WAVE_BANNER, ChromeElement.DOOR_LIGHT)
        for (hidden in parts) {
            val rig = rig(guestWave(20f), visibility = { it != hidden })
            assertEquals(hidden != ChromeElement.WAVE_LIST, rig.notices.list() != null, "$hidden")
            rig.lifecycle.startShift()
            rig.run(12)
            assertEquals(hidden != ChromeElement.WAVE_BANNER, rig.notices.banner() != null, "$hidden")
            assertEquals(hidden != ChromeElement.DOOR_LIGHT, rig.notices.litDoorIds().isNotEmpty(), "$hidden")
        }
        assertTrue(ChromePreset.CLEAN.visibleElements.none { it in parts })
    }

    @Test
    fun `the end of the shift takes the banner and the light away`() {
        val shiftSeconds = shipped.blueprintFor(shipped.levelCatalog.levels.first { it.id == LEVEL }).shiftLengthSeconds
        val rig = rig(guestWave(shiftSeconds + 5f))
        rig.lifecycle.startShift()
        rig.run(shiftSeconds.toInt() - 1)
        assertNotNull(rig.notices.banner())

        rig.run(2)

        assertTrue(rig.lifecycle.finalizeIfNeeded() || rig.lifecycle.isShiftEnded)
        assertNull(rig.notices.banner())
        assertEquals(emptySet(), rig.notices.litDoorIds())
    }

    private companion object {
        const val LEVEL = "wheel-works"
    }
}
