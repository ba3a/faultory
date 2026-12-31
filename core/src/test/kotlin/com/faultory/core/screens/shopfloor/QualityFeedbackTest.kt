package com.faultory.core.screens.shopfloor

import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.i18n.useShippedTexts
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.ShiftFailureCause
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class QualityFeedbackTest {
    @BeforeTest
    fun setUp() {
        useShippedTexts()
    }

    @Test
    fun `meter shows a dash before the first delivery and then the quality`() {
        assertEquals("Quality -", QualityMeter.label(null))
        assertEquals("Quality 66%", QualityMeter.label(200f / 3f))
        assertEquals(0f, QualityMeter.fillWidth(null))
    }

    @Test
    fun `meter marks the threshold on the same scale as the fill`() {
        assertEquals(QualityMeter.bounds().x + QualityMeter.fillWidth(75f), QualityMeter.thresholdX(75f))
        assertEquals(QualityMeter.bounds().width, QualityMeter.fillWidth(100f))
    }

    @Test
    fun `results name every cause of a failure`() {
        val tooFew = "Too few products: 2 good, 5 needed"
        val lowQuality = "Quality too low: 66%, 75% needed"

        assertEquals(listOf(tooFew), lines(ShiftFailureCause.TOO_FEW_PRODUCTS))
        assertEquals(listOf(lowQuality), lines(ShiftFailureCause.QUALITY_TOO_LOW))
        assertEquals(
            listOf(tooFew, lowQuality),
            lines(ShiftFailureCause.TOO_FEW_PRODUCTS, ShiftFailureCause.QUALITY_TOO_LOW)
        )
        assertEquals(emptyList(), lines())
    }

    @Test
    fun `a passed run names what its next star needed`() {
        val thresholds = LevelStarThresholds(5, 8, 12)
        fun line(counted: Int) = CompletionModalRenderer.nextStarLine(
            CompletedRunStats(0L, counted, 0, thresholds.starsFor(counted), true, emptyList()),
            thresholds
        )

        assertEquals("2 more for the next star", line(6))
        assertEquals("4 more for the next star", line(8))
        assertEquals("Every star earned", line(12))
    }

    private fun lines(vararg causes: ShiftFailureCause): List<String> = CompletionModalRenderer.failureLines(
        run = CompletedRunStats(0L, 2, 1, 0, false, emptyList(), 200f / 3f, causes.toList()),
        oneStar = 5,
        qualityThresholdPercent = 75f
    )
}
