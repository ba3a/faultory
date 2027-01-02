package com.faultory.core.shop.systems

import com.faultory.core.content.LevelLesson
import com.faultory.core.encounters.ProductShippedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.shop.LessonSnapshot

/**
 * Bounded luck: bends the rolls of [delegate] just enough that [lesson] surely happens.
 *
 * A roll says only its kind, so this counts products by what the production system does: a
 * human-operated machine rolls [ChanceKind.SABOTAGE] and, only if that fails,
 * [ChanceKind.PRODUCTION_DEFECT]; an automatic one rolls only the defect. One product is therefore
 * one successful sabotage roll or one defect roll. [ChanceKind.QA_DETECTION] rolls only for faulty
 * products.
 */
class LessonChanceOracle(
    private val delegate: ChanceOracle,
    private val lesson: LevelLesson,
    events: ShopFloorEvents,
    saved: LessonSnapshot = LessonSnapshot()
) : ChanceOracle {
    private var progress = saved

    init {
        events.observe { event ->
            if (event is ProductShippedEvent && !progress.hasDelivered) {
                progress = progress.copy(hasDelivered = true)
            }
        }
    }

    override fun roll(kind: ChanceKind, probability: Float): Boolean = when (kind) {
        ChanceKind.SABOTAGE -> rollSabotage(probability)
        ChanceKind.PRODUCTION_DEFECT -> rollDefect(probability)
        ChanceKind.QA_DETECTION -> rollDetection(probability)
        ChanceKind.QA_FALSE_POSITIVE,
        ChanceKind.WORKER_SLIP,
        ChanceKind.CLEANER_SPAWN,
        ChanceKind.VISITOR_TARGET,
        ChanceKind.PAPER_CHECK,
        ChanceKind.BELT_CARRY,
        ChanceKind.UPDATE_ORDER -> delegate.roll(kind, probability)
    }

    override fun pick(kind: ChanceKind, count: Int): Int = delegate.pick(kind, count)

    override fun lessonSnapshot(): LessonSnapshot = progress

    private fun rollSabotage(probability: Float): Boolean {
        val isForcedPending = lesson.sabotageAfterFirstDelivery && !progress.hasSabotaged
        val isSabotage = when {
            isForcedPending -> progress.hasDelivered
            lesson.noSabotage -> false
            else -> delegate.roll(ChanceKind.SABOTAGE, probability)
        }
        if (isSabotage) {
            progress = progress.copy(productsRolled = progress.productsRolled + 1, hasSabotaged = true)
        }
        return isSabotage
    }

    private fun rollDefect(probability: Float): Boolean {
        val isCapped = lesson.maxDefectsInARow > 0 && progress.defectsInARow >= lesson.maxDefectsInARow
        val isDue = lesson.defectByProduct > 0 && !progress.hasHadDefect &&
            progress.productsRolled + 1 >= lesson.defectByProduct
        val isDefect = when {
            isCapped -> false
            isDue -> true
            else -> delegate.roll(ChanceKind.PRODUCTION_DEFECT, probability)
        }
        progress = progress.copy(
            productsRolled = progress.productsRolled + 1,
            hasHadDefect = progress.hasHadDefect || isDefect,
            defectsInARow = if (isDefect) progress.defectsInARow + 1 else 0
        )
        return isDefect
    }

    private fun rollDetection(probability: Float): Boolean {
        val isFirst = !progress.hasInspectedFaulty
        progress = progress.copy(hasInspectedFaulty = true)
        return if (lesson.catchFirstFaulty && isFirst) true else delegate.roll(ChanceKind.QA_DETECTION, probability)
    }

    companion object {
        /** [delegate] itself when [lesson] is null. */
        fun over(
            delegate: ChanceOracle,
            lesson: LevelLesson?,
            events: ShopFloorEvents,
            saved: LessonSnapshot?
        ): ChanceOracle =
            if (lesson == null) delegate
            else LessonChanceOracle(delegate, lesson, events, saved ?: LessonSnapshot())
    }
}
