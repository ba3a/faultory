package com.faultory.editor.validation

import com.faultory.core.encounters.Condition
import com.faultory.editor.model.ConditionIdKind
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.EncounterCollection
import com.faultory.editor.model.NamedConditionCollection
import com.faultory.editor.model.ids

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
}
