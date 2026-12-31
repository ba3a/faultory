package com.faultory.editor.validation

import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.VisitorDefinition
import com.faultory.core.content.numbersNotPositive
import com.faultory.core.content.sharesOutOfRange
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.VisitorCollection
import com.faultory.editor.ui.tree.AssetSelection

object VisitorValidator : Validator<AssetSelection.Visitor> {
    override fun validate(selection: AssetSelection.Visitor, context: ValidationContext): List<ValidationIssue> {
        val document = context.document
        val visitor = VisitorCollection.find(document, selection.id) ?: return emptyList()
        return listOfNotNull(
            idIssue(visitor.id, document),
            workerIssue(visitor, document),
            error("visitSeconds", "visitSeconds must be above 0").takeUnless { visitor.visitSeconds > 0f },
        ) + behaviourIssues(visitor.behaviour)
    }

    private fun idIssue(id: String, document: EditorDocument): ValidationIssue? = when {
        id.isBlank() -> error("id", "Visitor id must not be blank")
        VisitorCollection.ids(document).count { it == id } > 1 -> error("id", "Duplicate visitor id '$id'")
        else -> null
    }

    private fun workerIssue(visitor: VisitorDefinition, document: EditorDocument): ValidationIssue? {
        if (document.shopCatalog.workers.any { it.id == visitor.workerId }) return null
        return error("workerId", "workerId '${visitor.workerId}' does not resolve to a worker")
    }

    private fun behaviourIssues(behaviour: VisitorBehaviour): List<ValidationIssue> =
        behaviour.numbersNotPositive().keys.map { error("behaviour.$it", "$it must be greater than zero") } +
            behaviour.sharesOutOfRange().keys.map { error("behaviour.$it", "$it must be from 0 to 1") }

    private fun error(field: String, message: String) = ValidationIssue(Severity.ERROR, message, fieldName = field)
}
