package com.faultory.editor.model

import com.faultory.core.i18n.LocaleDefinition
import com.faultory.core.i18n.isLanguageTag

sealed interface AddLanguageResult {
    data object Success : AddLanguageResult

    data class Refused(val message: String) : AddLanguageResult
}

/** Adds the language [tag] at the end of the cycle, with no interface texts yet. */
fun EditorDocument.addLanguage(tag: String, displayName: String): DocumentEdit<AddLanguageResult> {
    val refusal = when {
        !isLanguageTag(tag) -> "'$tag' is not a language tag such as de or pt-BR."
        locales.languages.any { it.tag.equals(tag, ignoreCase = true) } -> "The language '$tag' already exists."
        displayName.isBlank() -> "The language needs a display name."
        else -> null
    }
    if (refusal != null) return DocumentEdit(AddLanguageResult.Refused(refusal), this)
    val added = copy(
        locales = locales.copy(languages = locales.languages + LocaleDefinition(tag, displayName)),
        interfaceTexts = interfaceTexts + (tag to emptyMap()),
    )
    return DocumentEdit(AddLanguageResult.Success, added)
}
