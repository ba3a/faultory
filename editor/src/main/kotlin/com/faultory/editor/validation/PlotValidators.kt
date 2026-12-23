package com.faultory.editor.validation

import com.faultory.core.encounters.EncounterEffect
import com.faultory.core.encounters.readableCounterKey
import com.faultory.editor.model.ConditionIdKind
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.EncounterCollection
import com.faultory.editor.model.NamedConditionCollection
import com.faultory.editor.model.PlotCollection
import com.faultory.editor.model.ids
import com.faultory.editor.ui.tree.AssetSelection

object EncounterValidator : Validator<AssetSelection.Encounter> {
    override fun validate(selection: AssetSelection.Encounter, context: ValidationContext): List<ValidationIssue> {
        val document = context.document
        val encounter = EncounterCollection.find(document, selection.id) ?: return emptyList()
        val unknownTarget = (encounter.effect as? EncounterEffect.FireEvent)
            ?.takeUnless { EncounterCollection.contains(document, it.eventId) }
            ?.let {
                val message = "effect fires unknown encounter '${it.eventId}'"
                ValidationIssue(Severity.ERROR, message, fieldName = "effect")
            }
        return idIssues(EncounterCollection, selection.id, document) +
            conditionIssues(encounter.condition, "condition", document) +
            listOfNotNull(unknownTarget, unreadableKey(encounter.effect, document))
    }
}

private fun unreadableKey(effect: EncounterEffect, document: EditorDocument): ValidationIssue? {
    val key = (effect as? EncounterEffect.IncrementCounter)?.counterKey ?: return null
    if (readableCounterKey(key, document.levelCatalog.levels.map { it.id }) != null) return null
    val message = "no condition can read counter key '$key': it is not <counterName>.<scope>[.<suffix>]"
    return ValidationIssue(Severity.WARNING, message, fieldName = "effect")
}

object NamedConditionValidator : Validator<AssetSelection.NamedCondition> {
    override fun validate(
        selection: AssetSelection.NamedCondition,
        context: ValidationContext,
    ): List<ValidationIssue> {
        val document = context.document
        val named = NamedConditionCollection.find(document, selection.id) ?: return emptyList()
        val issues = idIssues(NamedConditionCollection, selection.id, document) +
            conditionIssues(named.body, "body", document)
        if (!refersToItself(selection.id, document)) return issues
        val message = "'${selection.id}' refers to itself through named conditions; the game would not start"
        return issues + ValidationIssue(Severity.ERROR, message, fieldName = "body")
    }

    private fun refersToItself(id: String, document: EditorDocument): Boolean {
        val seen = mutableSetOf<String>()
        fun reaches(from: String): Boolean =
            document.conditionLibrary.resolve(from)?.ids().orEmpty()
                .filter { it.kind == ConditionIdKind.CONDITION }
                .any { it.id == id || seen.add(it.id) && reaches(it.id) }
        return reaches(id)
    }
}

private fun idIssues(collection: PlotCollection<*>, id: String, document: EditorDocument): List<ValidationIssue> {
    val message = when {
        id.isBlank() -> "${collection.label} id must not be blank"
        collection.ids(document).count { it == id } > 1 -> "Duplicate ${collection.label} id '$id'"
        else -> return emptyList()
    }
    return listOf(ValidationIssue(Severity.ERROR, message, fieldName = "id"))
}
