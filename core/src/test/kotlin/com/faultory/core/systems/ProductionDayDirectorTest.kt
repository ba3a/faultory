package com.faultory.core.systems

import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.save.DayProgress
import com.faultory.core.save.ProductDeliveryStats
import com.faultory.core.save.ShiftFailureCause
import com.faultory.core.shop.ProductFaultReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProductionDayDirectorTest {
    @Test
    fun `director tracks good deliveries stars and product distribution`() {
        val director = ProductionDayDirector(
            shiftLengthSeconds = 60f,
            starThresholds = LevelStarThresholds(oneStar = 2, twoStar = 4, threeStar = 6),
            qualityThresholdPercent = 50f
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
            qualityThresholdPercent = 75f,
            initial = DayProgress(
                elapsedSeconds = 44f,
                hasStarted = true,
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

    @Test
    fun `the clock stands still until the director starts, and the phase is in the snapshot`() {
        val director = director(oneStar = 1)

        director.update(5f)
        assertEquals(0f, director.elapsedSeconds)
        assertFalse(director.snapshot().hasStarted)

        director.start()
        director.update(5f)
        assertEquals(5f, director.elapsedSeconds)
        assertTrue(director.snapshot().hasStarted)
    }

    @Test
    fun `quality is unknown before the first delivery`() {
        val director = director(oneStar = 1)

        assertNull(director.qualityPercent)
        assertTrue(director.meetsQuality)
        assertEquals(listOf(ShiftFailureCause.TOO_FEW_PRODUCTS), director.failureCauses)
    }

    @Test
    fun `quality below the threshold gives no stars despite enough good products`() {
        val director = director(oneStar = 2).deliver(good = 2, faulty = 1)

        assertEquals(0, director.earnedStars)
        assertFalse(director.hasPassed)
        assertEquals(listOf(ShiftFailureCause.QUALITY_TOO_LOW), director.failureCauses)

        val run = director.completedRunStats()
        assertEquals(0, run.starsEarned)
        assertFalse(run.passed)
        assertEquals(director.qualityPercent, run.qualityPercent)
        assertEquals(director.failureCauses, run.failureCauses)
    }

    @Test
    fun `quality exactly at the threshold passes`() {
        val director = director(oneStar = 1, threshold = 92.3f).deliver(good = 923, faulty = 77)

        assertTrue(director.meetsQuality)
        assertTrue(director.hasPassed)
        assertTrue(director.failureCauses.isEmpty())
    }

    @Test
    fun `too few and too faulty are both named`() {
        val director = director(oneStar = 5).deliver(good = 1, faulty = 2)

        assertEquals(
            listOf(ShiftFailureCause.TOO_FEW_PRODUCTS, ShiftFailureCause.QUALITY_TOO_LOW),
            director.failureCauses
        )
    }

    @Test
    fun `with target products only their good deliveries count for stars`() {
        val director = director(oneStar = 1, targets = listOf("servo"))

        director.recordShipment("gear", null)
        director.recordShipment("spring", null)
        director.recordShipment("servo", ProductFaultReason.PRODUCTION_DEFECT)

        assertEquals(0, director.countedProducts)
        assertEquals(0, director.earnedStars)
        assertTrue(ShiftFailureCause.TOO_FEW_PRODUCTS in director.failureCauses)

        director.recordShipment("servo", null)

        assertEquals(1, director.countedProducts)
        assertEquals(1, director.completedRunStats().countedProducts)
        assertEquals(75f, director.qualityPercent, "quality still counts every delivery")
        assertEquals(1, director.earnedStars)
    }

    @Test
    fun `without target products every good delivery counts`() {
        val director = director(oneStar = 1).deliver(good = 2, faulty = 0)
        director.recordShipment("gear", null)

        assertEquals(3, director.countedProducts)
    }

    private fun director(oneStar: Int, threshold: Float = 75f, targets: List<String> = emptyList()) =
        ProductionDayDirector(
            shiftLengthSeconds = 60f,
            starThresholds = LevelStarThresholds(oneStar, oneStar + 1, oneStar + 2),
            qualityThresholdPercent = threshold,
            targetProductIds = targets
        )

    private fun ProductionDayDirector.deliver(good: Int, faulty: Int) = apply {
        repeat(good) { recordShipment("wheel", null) }
        repeat(faulty) { recordShipment("wheel", ProductFaultReason.PRODUCTION_DEFECT) }
    }
}
