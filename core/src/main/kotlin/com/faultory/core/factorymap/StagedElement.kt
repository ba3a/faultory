package com.faultory.core.factorymap

import com.faultory.core.encounters.EvaluationContext

/** Which of an element's stages holds: the last one that does, or none. */
internal class StagedElement(val id: String, private val stages: List<Stage>) {
    private var winner = NONE

    /** Null while the element's own values apply. */
    val stage: Stage? get() = stages.getOrNull(winner)

    /** True when another stage holds than at the last read. */
    fun read(context: EvaluationContext): Boolean {
        val before = winner
        winner = stages.indexOfLast { it.condition.evaluate(context) }
        return winner != before
    }

    private companion object {
        const val NONE = -1
    }
}
