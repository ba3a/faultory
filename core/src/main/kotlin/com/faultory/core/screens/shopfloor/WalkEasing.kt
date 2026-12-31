package com.faultory.core.screens.shopfloor

/**
 * Where in a tile a walker is drawn when it has walked [progress] of it. It speeds up over the first
 * tile of a walk and slows down over the last.
 *
 * Looks only: the simulation keeps its constant speed, and each tile still takes the same time. An
 * eased tile meets a plain one at the plain speed, so the pace never jumps between them.
 */
internal fun easedWalkProgress(progress: Float, isFirstTile: Boolean, isLastTile: Boolean): Float = when {
    isFirstTile && isLastTile -> progress * progress * (1f + 2f * (1f - progress))
    isFirstTile -> easedIn(progress)
    isLastTile -> 1f - easedIn(1f - progress)
    else -> progress
}

/** From standing at 0 to the plain speed at 1. */
private fun easedIn(progress: Float): Float = progress * progress * (2f - progress)
