package com.faultory.editor.model

import com.faultory.core.encounters.Condition
import com.faultory.core.shop.PlacedShopObjectKind

/** What an id inside a condition names. */
enum class ConditionIdKind(val label: String) {
    LEVEL("level"),
    ENCOUNTER("encounter"),
    CONDITION("named condition"),
    PRODUCT("product"),
    WORKER("worker"),
    MACHINE("machine"),
}

data class ConditionId(val kind: ConditionIdKind, val id: String)

/**
 * The ids an authored condition names, at any depth. Every tool that renames, references or
 * validates ids in conditions reads them through this and [renameId].
 */
fun Condition.ids(): Set<ConditionId> =
    ownId()?.let { setOf(it) } ?: operands().flatMapTo(linkedSetOf()) { it.ids() }

fun Condition.names(kind: ConditionIdKind, id: String): Boolean = ConditionId(kind, id) in ids()

/** The id a leaf names. Exhaustive, so that a new condition type has to say whether it names one. */
private fun Condition.ownId(): ConditionId? = when (this) {
    is Condition.LevelCompleted -> ConditionId(ConditionIdKind.LEVEL, levelId)
    is Condition.LevelNotCompleted -> ConditionId(ConditionIdKind.LEVEL, levelId)
    is Condition.FactoryMetricAtLeast -> levelId?.let { ConditionId(ConditionIdKind.LEVEL, it) }
    is Condition.EncounterTriggered -> ConditionId(ConditionIdKind.ENCOUNTER, encounterId)
    is Condition.Ref -> ConditionId(ConditionIdKind.CONDITION, refId)
    is Condition.ProductsShipped -> productId?.let { ConditionId(ConditionIdKind.PRODUCT, it) }
    is Condition.ObjectPlaced -> ConditionId(
        when (kind) {
            PlacedShopObjectKind.WORKER -> ConditionIdKind.WORKER
            PlacedShopObjectKind.MACHINE -> ConditionIdKind.MACHINE
        },
        catalogId,
    )
    Condition.Always, Condition.Never,
    is Condition.CounterAtLeast, is Condition.CalendarBetween, is Condition.Random,
    is Condition.And, is Condition.Or, is Condition.Xor, is Condition.Not -> null
}

fun Condition.renameId(kind: ConditionIdKind, oldId: String, newId: String): Condition = rewriteLeaves { leaf ->
    if (leaf.ownId() != ConditionId(kind, oldId)) return@rewriteLeaves leaf
    when (leaf) {
        is Condition.LevelCompleted -> leaf.copy(levelId = newId)
        is Condition.LevelNotCompleted -> leaf.copy(levelId = newId)
        is Condition.FactoryMetricAtLeast -> leaf.copy(levelId = newId)
        is Condition.EncounterTriggered -> leaf.copy(encounterId = newId)
        is Condition.Ref -> leaf.copy(refId = newId)
        is Condition.ProductsShipped -> leaf.copy(productId = newId)
        is Condition.ObjectPlaced -> leaf.copy(catalogId = newId)
        else -> error("$leaf names an id it cannot rename")
    }
}

/** The condition with [rewrite] applied to everything that is not an operator. */
fun Condition.rewriteLeaves(rewrite: (Condition) -> Condition): Condition = when (this) {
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
