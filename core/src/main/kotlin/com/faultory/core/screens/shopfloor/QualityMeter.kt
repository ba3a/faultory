package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.config.UiMetrics
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey

/** What the HUD's quality meter shows and where, apart from the drawing itself. */
internal object QualityMeter {
    fun bounds(): Rectangle = Rectangle(
        UiMetrics.hudQualityMeterX,
        GameConfig.virtualHeight - UiMetrics.hudQualityMeterTopInset - UiMetrics.hudQualityMeterHeight,
        UiMetrics.hudQualityMeterWidth,
        UiMetrics.hudQualityMeterHeight
    )

    fun fillWidth(qualityPercent: Float?): Float =
        UiMetrics.hudQualityMeterWidth * (qualityPercent ?: 0f) / 100f

    fun thresholdX(thresholdPercent: Float): Float = bounds().x + fillWidth(thresholdPercent)

    /** Rounded down, so a failing run never reads as the threshold itself. */
    fun label(qualityPercent: Float?): String = Messages.format(
        UiMessageKey.HUD_QUALITY,
        qualityPercent?.let { "${it.toInt()}%" } ?: "-"
    )
}
