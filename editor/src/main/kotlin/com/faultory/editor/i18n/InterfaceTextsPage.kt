package com.faultory.editor.i18n

import com.faultory.core.i18n.UiMessageKey
import com.faultory.editor.model.EditorDocument

/** The Interface texts page: the keys of each group and the text of each in every language. */
object InterfaceTextsPage {
    /** The key prefixes, one tree entry each. */
    val groups: List<String> = UiMessageKey.entries.map(::groupOf).distinct()

    fun keysOf(group: String): List<UiMessageKey> = UiMessageKey.entries.filter { groupOf(it) == group }

    fun text(document: EditorDocument, tag: String, key: UiMessageKey): String =
        document.interfaceTexts[tag]?.get(key.path).orEmpty()

    /** An empty [value] removes the text. */
    fun withText(document: EditorDocument, tag: String, key: UiMessageKey, value: String): EditorDocument {
        if (text(document, tag, key) == value) return document
        val texts = document.interfaceTexts[tag].orEmpty()
        val changed = if (value.isEmpty()) texts - key.path else texts + (key.path to value)
        return document.copy(interfaceTexts = document.interfaceTexts + (tag to changed))
    }

    private fun groupOf(key: UiMessageKey): String = key.path.substringBefore('.')
}
