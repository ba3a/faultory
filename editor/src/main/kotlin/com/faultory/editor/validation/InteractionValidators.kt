package com.faultory.editor.validation

import com.faultory.core.graphics.InteractionIds
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.InteractionCollection
import com.faultory.editor.ui.tree.AssetSelection

object InteractionValidator : Validator<AssetSelection.Interaction> {
    override fun validate(selection: AssetSelection.Interaction, context: ValidationContext): List<ValidationIssue> {
        val document = context.document
        val interaction = InteractionCollection.find(document, selection.id) ?: return emptyList()
        return listOfNotNull(
            idIssue(interaction.id, document),
            error("payloadTransferAt", "must be from 0 to 1").takeUnless { interaction.payloadTransferAt in 0f..1f },
            error("durationSeconds", "must be above 0").takeUnless { interaction.durationSeconds > 0f },
            missingHandOff(document),
        )
    }

    private fun error(field: String, rule: String) = ValidationIssue(Severity.ERROR, "$field $rule", fieldName = field)

    private fun idIssue(id: String, document: EditorDocument): ValidationIssue? {
        val message = when {
            id.isBlank() -> "interaction id must not be blank"
            InteractionCollection.ids(document).count { it == id } > 1 -> "Duplicate interaction id '$id'"
            else -> return null
        }
        return ValidationIssue(Severity.ERROR, message, fieldName = "id")
    }
}

object InteractionsValidator : Validator<AssetSelection.InteractionsRoot> {
    override fun validate(
        selection: AssetSelection.InteractionsRoot,
        context: ValidationContext,
    ): List<ValidationIssue> = listOfNotNull(missingHandOff(context.document))
}

private fun missingHandOff(document: EditorDocument): ValidationIssue? {
    if (InteractionCollection.contains(document, InteractionIds.HAND_OFF)) return null
    val message = "interaction '${InteractionIds.HAND_OFF}' is missing; the game asks for it by name"
    return ValidationIssue(Severity.ERROR, message)
}
