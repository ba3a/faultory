package com.faultory.editor.validation

import com.faultory.core.encounters.Condition
import com.faultory.editor.model.levelIds
import com.faultory.editor.model.EditorDocument

/** A level id inside [condition] that names no level: the condition would never hold. */
fun conditionIssues(condition: Condition, fieldName: String, document: EditorDocument): List<ValidationIssue> {
    val known = document.levelCatalog.levels.map { it.id }.toSet()
    return condition.levelIds().filter { it !in known }.map {
        ValidationIssue(Severity.ERROR, "$fieldName names unknown level '$it'", fieldName = fieldName)
    }
}
