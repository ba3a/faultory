package com.faultory.core.screens.shopfloor

import com.faultory.core.content.LevelDefinition
import com.faultory.core.save.SaveRepository
import com.faultory.core.save.TutorialProgressRepository

interface ShiftLifecycleHost {
    val saveRepository: SaveRepository
    val tutorialProgressRepository: TutorialProgressRepository
    fun openLevel(level: LevelDefinition)
    fun openLevelSelection()
}
