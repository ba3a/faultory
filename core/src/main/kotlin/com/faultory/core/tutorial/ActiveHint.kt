package com.faultory.core.tutorial

import com.faultory.core.content.PurchaseOffer
import com.faultory.core.shop.TileCoordinate

/** One thing a hint points at. */
sealed interface HintMark {
    data class Card(val offer: PurchaseOffer) : HintMark
    data class Tile(val tile: TileCoordinate) : HintMark
    data class Placed(val objectId: String) : HintMark
    data object AutoAssignButton : HintMark
    data object QualityMeter : HintMark
}

/** How far a hint has escalated; each step is added to the ones before it. */
enum class HintStep {
    GLOW,
    PULSE,
    GESTURE,
    LINE
}

/** The one hint to draw now. */
data class ActiveHint(
    val hint: HintDefinition,
    val marks: List<HintMark>,
    val step: HintStep
)
