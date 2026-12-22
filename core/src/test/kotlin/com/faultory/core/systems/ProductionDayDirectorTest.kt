package com.faultory.core.systems

import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.save.DayProgress
import com.faultory.core.save.ProductDeliveryStats
import com.faultory.core.shop.ProductFaultReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProductionDayDirectorTest {
    @Test
    fun `director tracks good deliveries stars and product distribution`() {
        val director = ProductionDayDirector(
            shiftLengthSeconds = 60f,
            starThresholds = LevelStarThresholds(oneStar = 2, twoStar = 4, threeStar = 6)
        )

        director.recordShipment("wheel", null)
        director.recordShipment("wheel", ProductFaultReason.PRODUCTION_DEFECT)
        director.recordShipment("servo", null)
        director.recordShipment("servo", ProductFaultReason.SABOTAGE)

        assertEquals(2, director.deliveredGoodProducts)
        assertEquals(2, director.deliveredFaultyProducts)
        assertEquals(1, director.earnedStars)
        assertTrue(director.hasPassed)
        assertEquals(2, director.productDeliveryStats.size)
        assertEquals(1, director.productDeliveryStats.first { it.productId == "wheel" }.productionDefectCount)
        assertEquals(1, director.productDeliveryStats.first { it.productId == "servo" }.sabotageCount)
    }

    @Test
    fun `director completes run summary from delivered good thresholds`() {
        val director = ProductionDayDirector(
            shiftLengthSeconds = 45f,
            starThresholds = LevelStarThresholds(oneStar = 3, twoStar = 5, threeStar = 7),
            initial = DayProgress(
                elapsedSeconds = 44f,
                deliveredGoodProducts = 2,
                deliveredFaultyProducts = 1,
                productDeliveryStats = listOf(
                    ProductDeliveryStats(
                        productId = "gear",
                        goodCount = 2,
                        productionDefectCount = 1
                    )
                )
            )
        )

        director.recordShipment("gear", null)
        director.update(1f)

        val completedRun = director.completedRunStats()

        assertTrue(director.isShiftComplete)
        assertEquals(3, completedRun.goodProductsDelivered)
        assertEquals(1, completedRun.faultyProductsDelivered)
        assertEquals(1, completedRun.starsEarned)
        assertTrue(completedRun.passed)
        assertFalse(completedRun.productDeliveryStats.isEmpty())
    }
}
