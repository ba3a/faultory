package com.faultory.core.tutorial

import com.badlogic.gdx.files.FileHandle
import com.faultory.core.TestAssets
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemoryTutorialProgressRepository
import com.faultory.core.save.LocalPlayerPreferencesRepository
import com.faultory.core.save.TutorialProgress
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class TutorialSettingsTest {
    private val levels = FileSystemContentSource(TestAssets.root).load().levelCatalog.levels
    private val file = Files.createTempDirectory("settings").resolve("preferences.json").toFile()
    private val progress = InMemoryTutorialProgressRepository()
    private val settings =
        TutorialSettings(LocalPlayerPreferencesRepository(handleFactory = { FileHandle(file) }), progress)

    @Test
    fun `the hint switch flips and stays`() {
        assertEquals(false, settings.toggleHints())
        assertEquals(false, settings.hintsEnabled)
        assertEquals(true, settings.toggleHints())
    }

    @Test
    fun `replay brings back hints and bounded luck`() {
        progress.save(TutorialProgress(learnedSkills = setOf(HintSkill.ADD_QA), silencedHintIds = setOf("drag-worker")))

        settings.replayTutorial(levels)

        val replayed = progress.load()
        assertEquals(emptySet(), replayed.learnedSkills)
        assertEquals(emptySet(), replayed.silencedHintIds)
        assertEquals(levels.filter { it.lesson != null }.map { it.id }.toSet(), replayed.restartedLessonLevelIds)
        val passed = GameSave.forLevel("s", "shop", emptyList(), emptyList()).copy(bestStars = 3)
        levels.filter { it.lesson != null }.forEach { assertNotNull(replayed.activeLesson(it, passed)) }
    }
}
