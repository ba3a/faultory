package com.faultory.editor.model

import com.faultory.core.encounters.Condition

/**
 * The level ids an authored condition names, at any depth. Every tool that renames, references or
 * validates level ids reads conditions through these two functions.
 */
fun Condition.levelIds(): Set<String> = when (this) {
    is Condition.LevelCompleted -> setOf(levelId)
    is Condition.LevelNotCompleted -> setOf(levelId)
    is Condition.FactoryMetricAtLeast -> setOfNotNull(levelId)
    else -> operands().flatMapTo(linkedSetOf()) { it.levelIds() }
}

fun Condition.renameLevelId(oldId: String, newId: String): Condition = rewriteLeaves {
    when {
        it is Condition.LevelCompleted && it.levelId == oldId -> it.copy(levelId = newId)
        it is Condition.LevelNotCompleted && it.levelId == oldId -> it.copy(levelId = newId)
        it is Condition.FactoryMetricAtLeast && it.levelId == oldId -> it.copy(levelId = newId)
        else -> it
    }
}

fun Condition.renameEncounterId(oldId: String, newId: String): Condition = rewriteLeaves {
    if (it is Condition.EncounterTriggered && it.encounterId == oldId) it.copy(encounterId = newId) else it
}

private fun Condition.rewriteLeaves(rewrite: (Condition) -> Condition): Condition = when (this) {
    is Condition.And -> copy(operands = operands.map { it.rewriteLeaves(rewrite) })
    is Condition.Or -> copy(operands = operands.map { it.rewriteLeaves(rewrite) })
    is Condition.Xor -> copy(operands = operands.map { it.rewriteLeaves(rewrite) })
    is Condition.Not -> copy(operand = operand.rewriteLeaves(rewrite))
    else -> rewrite(this)
}

fun Condition.operands(): List<Condition> = when (this) {
    is Condition.And -> operands
    is Condition.Or -> operands
    is Condition.Xor -> operands
    is Condition.Not -> listOf(operand)
    else -> emptyList()
}
