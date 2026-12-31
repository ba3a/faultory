package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.UiMetrics
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import kotlin.math.ceil

/** Where the HUD shows the shift running out, as a bar that empties, and how it writes the time left. */
internal object ShiftClock {
    fun bounds(): Rectangle = hudArea(
        UiMetrics.hudQualityMeterX,
        UiMetrics.hudShiftBarTopInset,
        UiMetrics.hudQualityMeterWidth,
        UiMetrics.hudBarHeight
    )

    fun label(remainingSeconds: Float): String = Messages.format(UiMessageKey.HUD_TIME_LEFT, time(remainingSeconds))

    /** Minutes and seconds, rounded up, so that 0:00 is the end. */
    fun time(seconds: Float): String {
        val whole = ceil(seconds).toInt()
        return "%d:%02d".format(whole / SECONDS_PER_MINUTE, whole % SECONDS_PER_MINUTE)
    }

    private const val SECONDS_PER_MINUTE = 60
}
