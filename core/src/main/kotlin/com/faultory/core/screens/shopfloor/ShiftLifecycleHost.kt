package com.faultory.core.screens.shopfloor

import com.faultory.core.content.LevelDefinition
import com.faultory.core.save.SaveRepository
import com.faultory.core.save.TutorialProgressRepository

interface ShiftLifecycleHost {
    /** Every level of the factory, whose last runs together make its workforce. */
    val levelIds: List<String>
    val saveRepository: SaveRepository
    val tutorialProgressRepository: TutorialProgressRepository
    fun openLevel(level: LevelDefinition)
    fun openFactoryMap()
}
