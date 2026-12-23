package com.faultory.core.graphics

/** What a building on the factory map plays for its level's status. */
object BuildingActionResolver {
    fun actionFor(isLocked: Boolean, isWorking: Boolean): String = when {
        isLocked -> SpriteAction.LOCKED.id
        isWorking -> SpriteAction.WORKING.id
        else -> SpriteAction.IDLE.id
    }
}
