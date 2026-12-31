package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.UiMetrics
import com.faultory.core.content.LevelStarThresholds

/** Where the HUD shows how far the count is from each star. */
internal object GoalBar {
    fun bounds(): Rectangle = hudArea(
        UiMetrics.hudGoalBarX,
        UiMetrics.hudGoalBarTopInset,
        UiMetrics.hudGoalBarWidth,
        UiMetrics.hudBarHeight
    )

    fun fillWidth(count: Int, thresholds: LevelStarThresholds): Float =
        UiMetrics.hudGoalBarWidth * (count.toFloat() / thresholds.threeStar.coerceAtLeast(1)).coerceIn(0f, 1f)

    /** The middle of each star, which sits on its goal. */
    fun starXs(thresholds: LevelStarThresholds): List<Float> =
        thresholds.goals.map { bounds().x + fillWidth(it, thresholds) }
}
