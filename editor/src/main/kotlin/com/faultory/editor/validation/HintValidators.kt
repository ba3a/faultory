package com.faultory.editor.validation

import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.tutorial.HintDefinition
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.HintCollection
import com.faultory.editor.ui.tree.AssetSelection

private const val MAX_WORDS = 8

object HintValidator : Validator<AssetSelection.Hint> {
    override fun validate(selection: AssetSelection.Hint, context: ValidationContext): List<ValidationIssue> {
        val document = context.document
        val hint = HintCollection.find(document, selection.id) ?: return emptyList()
        return listOfNotNull(idIssue(hint.id, document)) +
            unknownLevels(hint, document) +
            sharedPriorities(hint, document) +
            longTexts(hint.id, document)
    }

    private fun idIssue(id: String, document: EditorDocument): ValidationIssue? {
        val message = when {
            id.isBlank() -> "hint id must not be blank"
            HintCollection.ids(document).count { it == id } > 1 -> "Duplicate hint id '$id'"
            else -> return null
        }
        return ValidationIssue(Severity.ERROR, message, fieldName = "id")
    }

    private fun unknownLevels(hint: HintDefinition, document: EditorDocument): List<ValidationIssue> {
        val known = document.levelCatalog.levels.map { it.id }.toSet()
        return hint.levels.filterNot { it in known }
            .map { ValidationIssue(Severity.ERROR, "unknown level '$it'", fieldName = "levels") }
    }

    private fun sharedPriorities(hint: HintDefinition, document: EditorDocument): List<ValidationIssue> {
        val others = HintCollection.entries(document)
            .filter { it.id != hint.id && it.priority == hint.priority }
        return others.flatMap { other ->
            hint.levels.filter { it in other.levels }.map { level ->
                val message = "hint '${other.id}' has the same priority ${hint.priority} on level '$level'"
                ValidationIssue(Severity.WARNING, message, fieldName = "priority")
            }
        }
    }

    /** A word is a part between spaces that holds a letter, so that a dash is none. */
    private fun longTexts(id: String, document: EditorDocument): List<ValidationIssue> {
        val key = CatalogMessageKey.HINT_TEXT
        return document.locales.locales().mapNotNull { locale ->
            val text = document.translations.value(key, key.category, id, locale)
            val words = text.split(' ').count { word -> word.any(Char::isLetter) }
            if (words <= MAX_WORDS) return@mapNotNull null
            val message = "the ${locale.toLanguageTag()} text has $words words, more than $MAX_WORDS"
            ValidationIssue(Severity.WARNING, message, fieldName = key.path)
        }
    }
}

object TutorialValidator : Validator<AssetSelection.TutorialRoot> {
    override fun validate(selection: AssetSelection.TutorialRoot, context: ValidationContext): List<ValidationIssue> {
        val catalog = context.document.hintCatalog
        return listOf("quietSeconds" to catalog.quietSeconds, "stepSeconds" to catalog.stepSeconds)
            .filterNot { (_, seconds) -> seconds > 0f }
            .map { (field, _) -> ValidationIssue(Severity.ERROR, "$field must be above 0", fieldName = field) }
    }
}
