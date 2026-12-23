package com.faultory.core.encounters

import com.faultory.core.config.CaptureSettings
import com.faultory.core.config.FaultoryJson
import com.faultory.core.factorymap.FactoryMetric
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import java.time.MonthDay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.SerializationException

class FactoryConditionTest {
    private val saves = InMemorySaveRepository().apply {
        save(levelSave("a", good = 10, workers = 3, machines = 0))
        save(levelSave("b", good = 5, workers = 0, machines = 2))
    }

    @Test
    fun `factory metric reads the whole factory or one level`() {
        val context = context()

        assertTrue(metric(FactoryMetric.GOOD_PRODUCTS, atLeast = 15).evaluate(context))
        assertFalse(metric(FactoryMetric.GOOD_PRODUCTS, atLeast = 16).evaluate(context))
        assertTrue(metric(FactoryMetric.AUTOMATION_PERCENT, atLeast = 40).evaluate(context))
        assertFalse(metric(FactoryMetric.AUTOMATION_PERCENT, atLeast = 41).evaluate(context))
        assertFalse(metric(FactoryMetric.WORKERS, atLeast = 1, levelId = "b").evaluate(context))
        assertTrue(metric(FactoryMetric.AUTOMATIC_PRODUCERS, atLeast = 2, levelId = "b").evaluate(context))
    }

    @Test
    fun `a whole-factory metric without the level list fails`() {
        val context = EvaluationContext(saves, EncounterProgress(), ConditionLibrary())

        assertFailsWith<IllegalStateException> { metric(FactoryMetric.WORKERS, atLeast = 1).evaluate(context) }
    }

    @Test
    fun `calendar between includes both days`() {
        val summer = between("06-10", "06-20")

        assertTrue(summer.evaluate(context("06-10")))
        assertTrue(summer.evaluate(context("06-20")))
        assertFalse(summer.evaluate(context("06-09")))
        assertFalse(summer.evaluate(context("06-21")))
    }

    @Test
    fun `calendar between passes New Year`() {
        val winter = between("12-15", "01-10")

        listOf("12-15", "12-31", "01-01", "01-10").forEach { assertTrue(winter.evaluate(context(it)), it) }
        listOf("01-11", "07-01", "12-14").forEach { assertFalse(winter.evaluate(context(it)), it) }
    }

    @Test
    fun `a capture run evaluates dates against its fixed date`() {
        val properties = mapOf(CaptureSettings.TIER_PROPERTY to "true", CaptureSettings.DATE_PROPERTY to "12-31")
        val settings = CaptureSettings.fromProperties { properties[it] }
        val context = EvaluationContext(
            saves, EncounterProgress(), ConditionLibrary(), dateSource = settings.dateSource
        )

        assertEquals(day("12-31"), context.today)
    }

    @Test
    fun `both conditions survive a JSON round trip`() {
        val conditions = listOf(
            metric(FactoryMetric.WORKERS, atLeast = 2),
            metric(FactoryMetric.GOOD_PRODUCTS, atLeast = 1, levelId = "a"),
            between("12-15", "01-10")
        )
        conditions.forEach {
            val json = FaultoryJson.instance.encodeToString(Condition.serializer(), it)
            assertEquals(it, FaultoryJson.instance.decodeFromString(Condition.serializer(), json))
        }
        val authored = """{"type":"calendar.between","from":"12-15","to":"01-10"}"""
        val decoded = FaultoryJson.instance.decodeFromString(Condition.serializer(), authored)
        assertEquals(between("12-15", "01-10"), decoded)
    }

    @Test
    fun `a malformed date fails to load`() {
        val authored = """{"type":"calendar.between","from":"13-01","to":"01-10"}"""

        assertFailsWith<SerializationException> {
            FaultoryJson.instance.decodeFromString(Condition.serializer(), authored)
        }
    }

    private fun metric(metric: FactoryMetric, atLeast: Int, levelId: String? = null) =
        Condition.FactoryMetricAtLeast(metric, levelId, atLeast)

    private fun day(raw: String): MonthDay = checkNotNull(MonthDaySerializer.parseOrNull(raw))

    private fun between(from: String, to: String) = Condition.CalendarBetween(day(from), day(to))

    private fun context(today: String = "06-15") = EvaluationContext(
        saveRepository = saves,
        encounterProgress = EncounterProgress(),
        conditionLibrary = ConditionLibrary(),
        levelIds = listOf("a", "b", "unplayed"),
        dateSource = { day(today) }
    )

    private fun levelSave(levelId: String, good: Int, workers: Int, machines: Int) =
        GameSave.forLevel(levelId, levelId, emptyList(), emptyList()).copy(
            lastCompletedRun = CompletedRunStats(
                completedAtEpochMillis = 0,
                goodProductsDelivered = good,
                faultyProductsDelivered = 0,
                starsEarned = 1,
                passed = true,
                productDeliveryStats = emptyList(),
                workers = workers,
                automaticProducers = machines
            )
        )
}
