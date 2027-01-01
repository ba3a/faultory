package com.faultory.editor.validation

import com.faultory.editor.model.CostumeCollection
import com.faultory.editor.ui.tree.AssetSelection

object CostumeValidator : Validator<AssetSelection.Costume> {
    override fun validate(selection: AssetSelection.Costume, context: ValidationContext): List<ValidationIssue> {
        val document = context.document
        val costume = CostumeCollection.find(document, selection.id) ?: return emptyList()
        return listOfNotNull(
            error("id", "Costume id must not be blank").takeIf { costume.id.isBlank() },
            error("id", "Duplicate costume id '${costume.id}'")
                .takeIf { CostumeCollection.ids(document).count { it == costume.id } > 1 },
            error("price", "price must be non-negative").takeIf { costume.price < 0 },
            error("speedFactor", "speedFactor must be above 0 and at most 1")
                .takeUnless { costume.speedFactor > 0f && costume.speedFactor <= 1f },
        ) + unlockConditionIssues(costume.unlockCondition, "unlockCondition", document)
    }

    private fun error(field: String, message: String) = ValidationIssue(Severity.ERROR, message, fieldName = field)
}
