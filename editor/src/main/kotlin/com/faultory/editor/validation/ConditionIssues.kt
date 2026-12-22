package com.faultory.editor.validation

import com.faultory.core.encounters.Condition
import com.faultory.editor.model.levelIds
import com.faultory.editor.repository.AssetRepository

/** A level id inside [condition] that names no level: the condition would never hold. */
fun conditionIssues(condition: Condition, fieldName: String, repository: AssetRepository): List<ValidationIssue> {
    val known = repository.levelCatalog.levels.map { it.id }.toSet()
    return condition.levelIds().filter { it !in known }.map {
        ValidationIssue(Severity.ERROR, "$fieldName names unknown level '$it'", fieldName = fieldName)
    }
}
