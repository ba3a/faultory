package com.faultory.core.screens.shopfloor

import com.faultory.core.config.UiMetrics
import com.faultory.core.shop.TileCoordinate

/** What a rejected command points at: a placed unit, or a bare tile. */
sealed interface BlinkTarget {
    data class PlacedUnit(val objectId: String) : BlinkTarget
    data class Tile(val tile: TileCoordinate) : BlinkTarget
}

class FailureBlinkController {
    var target: BlinkTarget? = null
        private set
    var remaining: Float = 0f
        private set

    fun start(objectId: String) = start(BlinkTarget.PlacedUnit(objectId))

    fun start(tile: TileCoordinate) = start(BlinkTarget.Tile(tile))

    private fun start(target: BlinkTarget) {
        this.target = target
        remaining = UiMetrics.failureBlinkSeconds
    }

    fun update(delta: Float) {
        if (remaining <= 0f) {
            return
        }
        remaining = (remaining - delta).coerceAtLeast(0f)
        if (remaining == 0f) {
            target = null
        }
    }

    fun isVisibleFrame(): Boolean {
        return remaining > 0f && ((remaining * 12f).toInt() and 1) == 1
    }
}
