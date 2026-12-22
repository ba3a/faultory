package com.faultory.editor.model

import com.faultory.core.encounters.Condition

/**
 * The level ids an authored condition names, at any depth. Every tool that renames, references or
 * validates level ids reads conditions through these two functions.
 */
fun Condition.levelIds(): Set<String> = when (this) {
    is Condition.LevelCompleted -> setOf(levelId)
    is Condition.LevelNotCompleted -> setOf(levelId)
    else -> operands().flatMapTo(linkedSetOf()) { it.levelIds() }
}

fun Condition.renameLevelId(oldId: String, newId: String): Condition = when (this) {
    is Condition.LevelCompleted -> if (levelId == oldId) copy(levelId = newId) else this
    is Condition.LevelNotCompleted -> if (levelId == oldId) copy(levelId = newId) else this
    is Condition.And -> copy(operands = operands.map { it.renameLevelId(oldId, newId) })
    is Condition.Or -> copy(operands = operands.map { it.renameLevelId(oldId, newId) })
    is Condition.Xor -> copy(operands = operands.map { it.renameLevelId(oldId, newId) })
    is Condition.Not -> copy(operand = operand.renameLevelId(oldId, newId))
    else -> this
}

private fun Condition.operands(): List<Condition> = when (this) {
    is Condition.And -> operands
    is Condition.Or -> operands
    is Condition.Xor -> operands
    is Condition.Not -> listOf(operand)
    else -> emptyList()
}
