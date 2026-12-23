package com.faultory.editor.validation

import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.i18n.messagePlaceholders
import com.faultory.editor.i18n.InterfaceTextsPage
import com.faultory.editor.ui.tree.AssetSelection

/** Every text of a group exists in every language, is a usable pattern and takes the same arguments. */
object InterfaceTextsValidator : Validator<AssetSelection.InterfaceTexts> {
    override fun validate(
        selection: AssetSelection.InterfaceTexts,
        context: ValidationContext,
    ): List<ValidationIssue> = InterfaceTextsPage.keysOf(selection.group).flatMap { issuesOf(it, context) }

    private fun issuesOf(key: UiMessageKey, context: ValidationContext): List<ValidationIssue> {
        val locales = context.document.locales
        val fallback = InterfaceTextsPage.text(context.document, locales.fallback, key)
        val expected = if (fallback.isEmpty()) null else placeholdersOrNull(fallback)
        return locales.languages.mapNotNull { language ->
            val text = InterfaceTextsPage.text(context.document, language.tag, key)
            val field = "${key.path} (${language.tag})"
            when {
                text.isEmpty() -> ValidationIssue(
                    if (language.tag == locales.fallback) Severity.ERROR else Severity.WARNING,
                    "$field has no text",
                    fieldName = field,
                )
                else -> patternProblem(text, expected)?.let {
                    ValidationIssue(Severity.ERROR, "$field $it", fieldName = field)
                }
            }
        }
    }

    private fun patternProblem(text: String, expected: Set<Int>?): String? {
        val actual = placeholdersOrNull(text) ?: return "is not a valid message pattern"
        if (expected == null || actual == expected) return null
        return "has other placeholders than the fallback text"
    }

    private fun placeholdersOrNull(pattern: String): Set<Int>? = try {
        messagePlaceholders(pattern)
    } catch (_: IllegalArgumentException) {
        null
    }
}
