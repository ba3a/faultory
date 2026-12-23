package com.faultory.core.factorymap

import kotlin.test.Test
import kotlin.test.assertEquals

class FactoryMetricsTest {
    @Test
    fun `a factory with no workers and no machines has no automation`() {
        assertEquals(0f, FactoryMetrics(emptyList()).value(FactoryMetric.AUTOMATION_PERCENT))
    }
}
