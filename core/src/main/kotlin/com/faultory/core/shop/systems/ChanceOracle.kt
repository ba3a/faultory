package com.faultory.core.shop.systems

import com.faultory.core.shop.LessonSnapshot
import kotlin.random.Random

/**
 * Every probabilistic outcome the shop floor simulation rolls, named so capture mode can cue or
 * force one without reaching into the systems that roll them.
 */
enum class ChanceKind {
    SABOTAGE,
    PRODUCTION_DEFECT,
    QA_DETECTION,
    QA_FALSE_POSITIVE,
    WORKER_SLIP,
    CLEANER_SPAWN,
    VISITOR_TARGET,
    PAPER_CHECK,
    BELT_CARRY,
    UPDATE_ORDER
}

/**
 * The one source of chance on the floor. [RandomChanceOracle] draws from a [Random]; capture mode
 * substitutes a directable oracle instead, so a shot can be cued or scripted rather than left to
 * chance.
 */
interface ChanceOracle {
    /** One yes/no roll against [probability], named by [kind]. */
    fun roll(kind: ChanceKind, probability: Float): Boolean

    /**
     * One index of [count] equally likely ones, named by [kind]. Abstract, so that a decorator cannot
     * forget to pass it on.
     */
    fun pick(kind: ChanceKind, count: Int): Int

    /** The bounded-luck progress to save; a decorator passes its delegate's on. */
    fun lessonSnapshot(): LessonSnapshot? = null
}

/** The shipping game's oracle: an ordinary random roll, named but otherwise unaffected. */
class RandomChanceOracle(private val random: Random) : ChanceOracle {
    override fun roll(kind: ChanceKind, probability: Float): Boolean = random.nextFloat() < probability

    /** Draws nothing when there is only one to pick. */
    override fun pick(kind: ChanceKind, count: Int): Int = if (count == 1) 0 else random.nextInt(count)
}
