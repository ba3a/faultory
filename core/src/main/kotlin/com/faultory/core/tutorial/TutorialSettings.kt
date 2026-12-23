package com.faultory.core.tutorial

import com.faultory.core.content.LevelDefinition
import com.faultory.core.save.PlayerPreferencesRepository
import com.faultory.core.save.TutorialProgressRepository

/** What the player can change about the tutorial outside a level. */
class TutorialSettings(
    private val preferences: PlayerPreferencesRepository,
    private val progress: TutorialProgressRepository
) {
    val hintsEnabled: Boolean get() = preferences.load().hintsEnabled

    /** Returns the new state of the switch. */
    fun toggleHints(): Boolean = preferences.update { it.copy(hintsEnabled = !it.hintsEnabled) }.hintsEnabled

    /**
     * Forgets learned skills and silenced hints, and gives every lesson of [levels] its bounded luck
     * again. Stars, unlocks and everything else the player earned stay.
     */
    fun replayTutorial(levels: List<LevelDefinition>) {
        val lessons = levels.filter { it.lesson != null }.map { it.id }.toSet()
        progress.save(
            progress.load().copy(
                learnedSkills = emptySet(),
                silencedHintIds = emptySet(),
                restartedLessonLevelIds = lessons
            )
        )
    }
}
