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

    /** Rounded up, so that 0:00 is the end. */
    fun label(remainingSeconds: Float): String {
        val seconds = ceil(remainingSeconds).toInt()
        val clock = "%d:%02d".format(seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE)
        return Messages.format(UiMessageKey.HUD_TIME_LEFT, clock)
    }

    private const val SECONDS_PER_MINUTE = 60
}
