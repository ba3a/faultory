package com.faultory.core.factorymap

import com.faultory.core.save.CompletedRunStats

/** The factory as it stands now: the sum of [runs], the last completed run of each level read. */
class FactoryMetrics(runs: List<CompletedRunStats>) {
    private val goodProducts = runs.sumOf { it.goodProductsDelivered }
    private val workers = runs.sumOf { it.workers }
    private val automaticProducers = runs.sumOf { it.automaticProducers }

    fun value(metric: FactoryMetric): Float = when (metric) {
        FactoryMetric.GOOD_PRODUCTS -> goodProducts.toFloat()
        FactoryMetric.WORKERS -> workers.toFloat()
        FactoryMetric.AUTOMATIC_PRODUCERS -> automaticProducers.toFloat()
        FactoryMetric.AUTOMATION_PERCENT -> {
            val staff = automaticProducers + workers
            if (staff == 0) 0f else automaticProducers * PERCENT / staff
        }
    }

    /** People left and machines took over, compared with [before]. */
    fun replacedWorkersSince(before: FactoryMetrics): Boolean =
        workers < before.workers && automaticProducers > before.automaticProducers

    private companion object {
        const val PERCENT = 100f
    }
}
