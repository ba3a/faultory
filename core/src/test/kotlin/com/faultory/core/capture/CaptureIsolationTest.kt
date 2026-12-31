package com.faultory.core.capture

import com.badlogic.gdx.files.FileHandle
import com.faultory.core.TestAssets
import com.faultory.core.config.CaptureSettings
import com.faultory.core.config.CaptureTier
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.headless.HeadlessGame
import com.faultory.core.headless.guestWave
import com.faultory.core.headless.withWaves
import com.faultory.core.save.InMemoryMapProgressRepository
import com.faultory.core.save.LocalMapProgressRepository
import com.faultory.core.save.LocalSaveRepository
import com.faultory.core.save.MapProgress
import com.faultory.core.save.MapSeenState
import com.faultory.core.save.LocalTutorialProgressRepository
import com.faultory.core.save.SavePathResolver
import com.faultory.core.screens.factorymap.seeMap
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Locks capture mode's one invariant: a tainted run's persistence root must never be the player's
 * real save root. See the "Capture mode" section of CLAUDE.md.
 */
class CaptureIsolationTest {
    @Test
    fun `every declared tier has an explicit taint classification recorded here`() {
        // Forces a look at this file whenever a tier is added - a silently-omitted classification
        // would otherwise default to "not tainted" without anyone deciding that on purpose.
        assertEquals(4, CaptureTier.entries.size, "a new CaptureTier must be classified here")
        assertEquals(
            setOf(CaptureTier.DIRECTED, CaptureTier.DEVELOPER),
            CaptureTier.entries.filter { it.isTainted }.toSet()
        )
    }

    @Test
    fun `a settings object built from every tier resolves persistence correctly`() {
        for (tier in CaptureTier.entries) {
            val settings = settingsFor(tier)
            val root = persistenceRootFor(settings)
            if (settings.isTainted) {
                assertNotEquals(
                    SavePathResolver.defaultRootDirectory(),
                    root,
                    "requestedTier=$tier (effective tier=${settings.tier}) must not resolve to the real save root"
                )
            } else {
                assertEquals(
                    SavePathResolver.defaultRootDirectory(),
                    root,
                    "requestedTier=$tier (effective tier=${settings.tier}) must resolve to the real save root"
                )
            }
        }
    }

    @Test
    fun `DEVELOPER without an override lands under the dedicated capture root`() {
        assertEquals(SavePathResolver.captureRootDirectory(), persistenceRootFor(settingsFor(CaptureTier.DEVELOPER)))
    }

    @Test
    fun `an explicit save root override is honoured over the capture root default`() {
        val overridden = settingsFor(CaptureTier.DEVELOPER).copy(saveRootOverride = "D:/wherever")
        assertEquals("D:/wherever", persistenceRootFor(overridden))
    }

    @Test
    fun `RECORDING and DIRECTED are not implemented yet, so today they behave exactly like OFF`() {
        // This is the fallback this iteration relies on, not a design goal in itself - once either
        // tier is actually implemented, this test (and the taint classification above) is what
        // must be revisited.
        val offRoot = persistenceRootFor(settingsFor(CaptureTier.OFF))
        assertEquals(offRoot, persistenceRootFor(settingsFor(CaptureTier.RECORDING)))
        assertEquals(offRoot, persistenceRootFor(settingsFor(CaptureTier.DIRECTED)))
    }

    @Test
    fun `a tainted run keeps its tutorial progress away from the player's`() {
        val playerFile = LocalTutorialProgressRepository.pathIn(SavePathResolver.defaultRootDirectory())
        for (tier in CaptureTier.entries) {
            val settings = settingsFor(tier)
            if (!settings.isTainted) continue
            assertNotEquals(playerFile, LocalTutorialProgressRepository.pathIn(persistenceRootFor(settings)), "$tier")
        }
    }

    @Test
    fun `a tainted run keeps its map progress away from the player's`() {
        val playerFile = LocalMapProgressRepository.pathIn(SavePathResolver.defaultRootDirectory())
        for (tier in CaptureTier.entries) {
            val settings = settingsFor(tier)
            if (!settings.isTainted) continue
            assertNotEquals(playerFile, LocalMapProgressRepository.pathIn(persistenceRootFor(settings)), "$tier")
        }
    }

    @Test
    fun `a tainted run's return scene records what it saw under its own root only`() {
        val captureRoot = Files.createTempDirectory("capture-map").toFile()
        try {
            val root = persistenceRootFor(
                settingsFor(CaptureTier.DEVELOPER).copy(saveRootOverride = captureRoot.path)
            )
            val progress = LocalMapProgressRepository(root) {
                FileHandle(File(LocalMapProgressRepository.pathIn(root)))
            }

            seeMap(progress, MapSeenState(unlockedLevelIds = setOf("a")), null, null, emptyMap())

            assertNotEquals(SavePathResolver.defaultRootDirectory(), root)
            assertTrue(File(LocalMapProgressRepository.pathIn(captureRoot.path)).isFile)
        } finally {
            captureRoot.deleteRecursively()
        }
    }

    @Test
    fun `a tainted shift with waves saves under its own root only`() {
        val captureRoot = Files.createTempDirectory("capture-waves").toFile()
        try {
            val root = persistenceRootFor(
                settingsFor(CaptureTier.DEVELOPER).copy(saveRootOverride = captureRoot.path)
            )
            val written = mutableListOf<String>()
            val levelId = "wheel-works"
            val shipped = FileSystemContentSource(TestAssets.root).load()
            val content = shipped.withWaves(levelId, guestWave(startSeconds = 12f))
            val saves = LocalSaveRepository(rootDirectory = root) { slotId ->
                val file = File(root, "$slotId.json")
                written += file.path
                FileHandle(file)
            }
            val session = HeadlessGame(content, saveRepository = saves).openLevel(levelId)

            session.runToShiftEnd()

            assertEquals(1L, session.report().counters["visitor.entered.$levelId"])
            assertNotEquals(SavePathResolver.defaultRootDirectory(), root)
            assertTrue(written.isNotEmpty() && written.all { it.startsWith(captureRoot.path) }, "$written")
            assertTrue(File(root, "$levelId.json").isFile)
        } finally {
            captureRoot.deleteRecursively()
        }
    }

    @Test
    fun `a capture run shows a fixed visit and counts none`() {
        val stored = MapProgress(visitNumber = 41L)
        val progress = InMemoryMapProgressRepository(stored)

        val first = mapVisitNumberFor(settingsFor(CaptureTier.DEVELOPER), progress)

        assertEquals(first, mapVisitNumberFor(settingsFor(CaptureTier.DEVELOPER), progress))
        assertEquals(stored, progress.load())
        assertEquals(42L, mapVisitNumberFor(settingsFor(CaptureTier.OFF), progress))
    }

    private fun settingsFor(tier: CaptureTier): CaptureSettings = CaptureSettings(
        requestedTier = tier,
        levelId = null,
        seed = 0L,
        presetName = "NORMAL",
        timelinePath = null,
        exportOnLaunch = false,
        outDir = null,
        fps = 60,
        borderless = false,
        saveRootOverride = null
    )
}
