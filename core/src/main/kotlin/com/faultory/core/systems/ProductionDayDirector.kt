package com.faultory.core.systems

import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.DayProgress
import com.faultory.core.save.ProductDeliveryStats
import com.faultory.core.save.ShiftFailureCause
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.shop.RunStaffing

class ProductionDayDirector(
    private val shiftLengthSeconds: Float,
    private val starThresholds: LevelStarThresholds,
    val qualityThresholdPercent: Float,
    initial: DayProgress = DayProgress(),
    /** See [com.faultory.core.content.LevelDefinition.targetProductIds]. */
    private val targetProductIds: List<String> = emptyList()
) {
    private val deliveryStatsByProductId = linkedMapOf<String, ProductDeliveryStats>().apply {
        for (stats in initial.productDeliveryStats) {
            put(stats.productId, stats)
        }
    }

    /** False during prep: the clock does not advance until [start]. */
    var hasStarted: Boolean = initial.hasStarted
        private set

    var elapsedSeconds: Float = initial.elapsedSeconds
        private set

    /** True once this shift's end was reported; a shift reports it once, however often it opens. */
    var isCompletionReported: Boolean = initial.isCompletionReported
        private set

    var deliveredGoodProducts: Int = initial.deliveredGoodProducts
        private set

    var deliveredFaultyProducts: Int = initial.deliveredFaultyProducts
        private set

    val shiftProgress: Float
        get() = (elapsedSeconds / shiftLengthSeconds).coerceIn(0f, 1f)

    val remainingSeconds: Float
        get() = (shiftLengthSeconds - elapsedSeconds).coerceAtLeast(0f)

    val totalDeliveredProducts: Int
        get() = deliveredGoodProducts + deliveredFaultyProducts

    /** Good deliveries that count for stars: those of the target products, or all without targets. */
    val countedProducts: Int
        get() = if (targetProductIds.isEmpty()) {
            deliveredGoodProducts
        } else {
            targetProductIds.sumOf { deliveryStatsByProductId[it]?.goodCount ?: 0 }
        }

    /** Good deliveries in percent of all deliveries; null before the first delivery. */
    val qualityPercent: Float?
        get() = totalDeliveredProducts.takeIf { it > 0 }?.let { deliveredGoodProducts * 100f / it }

    /**
     * True until a delivery pulls quality under the threshold. Dividing two exact integers rounds to
     * the same Float as the authored threshold, so a run exactly at it passes.
     */
    val meetsQuality: Boolean
        get() = qualityPercent?.let { it >= qualityThresholdPercent } ?: true

    val failureCauses: List<ShiftFailureCause>
        get() = buildList {
            if (countedProducts < starThresholds.oneStar) add(ShiftFailureCause.TOO_FEW_PRODUCTS)
            if (!meetsQuality) add(ShiftFailureCause.QUALITY_TOO_LOW)
        }

    val earnedStars: Int
        get() = if (meetsQuality) starThresholds.starsFor(countedProducts) else 0

    val hasPassed: Boolean
        get() = earnedStars > 0

    val isShiftComplete: Boolean
        get() = elapsedSeconds >= shiftLengthSeconds

    val productDeliveryStats: List<ProductDeliveryStats>
        get() = deliveryStatsByProductId.values.sortedBy { it.productId }

    fun start() {
        hasStarted = true
    }

    fun markCompletionReported() {
        isCompletionReported = true
    }

    fun update(deltaSeconds: Float) {
        if (!hasStarted) return
        elapsedSeconds = (elapsedSeconds + deltaSeconds).coerceAtMost(shiftLengthSeconds)
    }

    fun recordShipment(productId: String, faultReason: ProductFaultReason?) {
        val current = deliveryStatsByProductId[productId] ?: ProductDeliveryStats(productId = productId)
        val updated = when (faultReason) {
            null -> {
                deliveredGoodProducts += 1
                current.copy(goodCount = current.goodCount + 1)
            }

            ProductFaultReason.PRODUCTION_DEFECT -> {
                deliveredFaultyProducts += 1
                current.copy(productionDefectCount = current.productionDefectCount + 1)
            }

            ProductFaultReason.SABOTAGE -> {
                deliveredFaultyProducts += 1
                current.copy(sabotageCount = current.sabotageCount + 1)
            }
        }
        deliveryStatsByProductId[productId] = updated
    }

    /** This director's own slice of a [com.faultory.core.save.ShiftSnapshot]. */
    fun snapshot(): DayProgress = DayProgress(
        elapsedSeconds = elapsedSeconds,
        deliveredGoodProducts = deliveredGoodProducts,
        deliveredFaultyProducts = deliveredFaultyProducts,
        productDeliveryStats = productDeliveryStats,
        hasStarted = hasStarted,
        isCompletionReported = isCompletionReported
    )

    fun completedRunStats(staffing: RunStaffing = RunStaffing()): CompletedRunStats {
        return CompletedRunStats(
            completedAtEpochMillis = System.currentTimeMillis(),
            goodProductsDelivered = deliveredGoodProducts,
            faultyProductsDelivered = deliveredFaultyProducts,
            starsEarned = earnedStars,
            passed = hasPassed,
            productDeliveryStats = productDeliveryStats,
            qualityPercent = qualityPercent,
            failureCauses = failureCauses,
            countedProducts = countedProducts,
            workers = staffing.workers,
            automaticProducers = staffing.automaticProducers
        )
    }
}
