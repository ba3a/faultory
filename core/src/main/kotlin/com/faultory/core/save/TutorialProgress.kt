package com.faultory.core.save

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelLesson
import com.faultory.core.tutorial.HintSkill
import kotlinx.serialization.Serializable

/** What the tutorial remembers about the player, across all levels. */
@Serializable
data class TutorialProgress(
    /** Passed levels that have bounded luck again until the next pass. */
    val restartedLessonLevelIds: Set<String> = emptySet(),
    /** What the player has done once; no hint teaches it again. */
    val learnedSkills: Set<HintSkill> = emptySet(),
    /** Hints the player closed for good. */
    val silencedHintIds: Set<String> = emptySet(),
    /** Workers and machines bought at least once; their bank cards are no longer new. */
    val usedUnitIds: Set<String> = emptySet()
) {
    /** The guarantees a shift of [level] runs under: until its first pass, or after a restart. */
    fun activeLesson(level: LevelDefinition, save: GameSave): LevelLesson? =
        level.lesson?.takeIf { save.bestStars == 0 || level.id in restartedLessonLevelIds }
}
