package com.faultory.core.shop.systems

import com.faultory.core.content.LevelWave
import com.faultory.core.content.VisitorDefinition

/** The waves of a level on its shift clock, which [WaveSystem] advances only once the shift has started. */
class WaveSchedule(
    val waves: List<LevelWave> = emptyList(),
    val visitorsById: Map<String, VisitorDefinition> = emptyMap(),
    initialElapsedSeconds: Float = 0f
) {
    var elapsedSeconds: Float = initialElapsedSeconds
        private set

    fun advance(deltaSeconds: Float) {
        elapsedSeconds += deltaSeconds
    }
}
