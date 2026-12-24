package com.faultory.core.graphics

/** The action of an interface part's art. A part that cannot be used does not also show hover. */
object InterfaceActionResolver {
    fun actionFor(isAvailable: Boolean = true, isHovered: Boolean = false): String = when {
        !isAvailable -> SpriteAction.DISABLED
        isHovered -> SpriteAction.HOVER
        else -> SpriteAction.IDLE
    }.id
}
