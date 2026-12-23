package com.faultory.editor.validation

import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.MapEvent
import com.faultory.editor.model.ConditionIdKind
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.EncounterCollection
import com.faultory.editor.model.InteractionCollection
import com.faultory.editor.model.NamedConditionCollection
import com.faultory.editor.model.ids
import com.faultory.editor.model.operands

/**
 * [conditionIssues] for a condition that unlocks or changes something in a level. It also warns when
 * the condition reads a map counter, which a player raises by idling on the factory map.
 */
fun unlockConditionIssues(condition: Condition, fieldName: String, document: EditorDocument): List<ValidationIssue> =
    conditionIssues(condition, fieldName, document) +
        mapCounters(condition, document, mutableSetOf()).map {
            ValidationIssue(
                Severity.WARNING,
                "$fieldName reads '$it', which a player raises by idling on the factory map",
                fieldName = fieldName
            )
        }

/** The map counters [condition] reads, through named conditions too. */
private fun mapCounters(condition: Condition, document: EditorDocument, seen: MutableSet<String>): Set<String> =
    when (condition) {
        is Condition.CounterAtLeast ->
            setOfNotNull(condition.counterName.takeIf { it.startsWith(MapEvent.COUNTER_PREFIX) })

        is Condition.Ref -> document.conditionLibrary.resolve(condition.refId)
            ?.takeIf { seen.add(condition.refId) }
            ?.let { mapCounters(it, document, seen) }
            .orEmpty()

        else -> condition.operands().flatMapTo(linkedSetOf()) { mapCounters(it, document, seen) }
    }

/** An id inside [condition] that names nothing. */
fun conditionIssues(condition: Condition, fieldName: String, document: EditorDocument): List<ValidationIssue> =
    condition.ids().filter { it.id !in knownIds(it.kind, document) }.map {
        ValidationIssue(Severity.ERROR, "$fieldName names unknown ${it.kind.label} '${it.id}'", fieldName = fieldName)
    }

private fun knownIds(kind: ConditionIdKind, document: EditorDocument): List<String> = when (kind) {
    ConditionIdKind.LEVEL -> document.levelCatalog.levels.map { it.id }
    ConditionIdKind.ENCOUNTER -> EncounterCollection.ids(document)
    ConditionIdKind.CONDITION -> NamedConditionCollection.ids(document)
    ConditionIdKind.PRODUCT -> document.shopCatalog.products.map { it.id }
    ConditionIdKind.WORKER -> document.shopCatalog.workers.map { it.id }
    ConditionIdKind.MACHINE -> document.shopCatalog.machines.map { it.id }
    ConditionIdKind.INTERACTION -> InteractionCollection.ids(document)
}
