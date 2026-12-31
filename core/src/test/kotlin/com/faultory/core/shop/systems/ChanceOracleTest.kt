package com.faultory.core.shop.systems

import com.faultory.core.capture.ScriptedChanceOracle
import com.faultory.core.content.LevelLesson
import com.faultory.core.encounters.ShopFloorEvents
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChanceOracleTest {
    @Test
    fun `a probability of 1 always rolls true`() {
        val oracle = RandomChanceOracle(Random(0L))
        assertTrue(oracle.roll(ChanceKind.SABOTAGE, 1f))
    }

    @Test
    fun `a probability of 0 always rolls false`() {
        val oracle = RandomChanceOracle(Random(0L))
        assertFalse(oracle.roll(ChanceKind.SABOTAGE, 0f))
    }

    @Test
    fun `the same seed rolls the same sequence regardless of kind`() {
        val first = RandomChanceOracle(Random(42L))
        val second = RandomChanceOracle(Random(42L))
        val probability = 0.5f
        repeat(20) {
            val firstRoll = first.roll(ChanceKind.QA_DETECTION, probability)
            val secondRoll = second.roll(ChanceKind.QA_DETECTION, probability)
            assertEquals(firstRoll, secondRoll)
        }
    }

    @Test
    fun `a pick reaches every index and draws nothing when there is only one`() {
        val oracle = RandomChanceOracle(Random(0L))
        assertEquals(setOf(0, 1, 2), List(50) { oracle.pick(ChanceKind.VISITOR_TARGET, 3) }.toSet())

        val drawn = Random(1L)
        assertEquals(0, RandomChanceOracle(drawn).pick(ChanceKind.VISITOR_TARGET, 1))
        assertEquals(Random(1L).nextInt(), drawn.nextInt())
    }

    @Test
    fun `every decorator passes a pick on`() {
        val last = chanceOracle(pick = { it - 1 }) { _, _ -> false }
        val lesson = LessonChanceOracle(last, LevelLesson(), ShopFloorEvents())

        assertEquals(4, ScriptedChanceOracle(lesson).pick(ChanceKind.VISITOR_TARGET, 5))
    }
}
