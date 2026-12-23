package com.faultory.editor.ui.inspector

import kotlinx.serialization.json.JsonObject

/** One object of a form: its editors, over the JSON that holds what they do not. */
data class FormObject(val editors: List<PropertyEditor>, val template: JsonObject) {
    /** This object with the values the form holds now. */
    fun json(): JsonObject = EditorCommitter.commit(editors, template)

    /** This object and every object the form shows inside it. */
    fun walk(): Sequence<FormObject> = sequenceOf(this) +
        editors.asSequence().flatMap { nested(it) }.flatMap { it.walk() }

    /** The object that [editor] is a field of; null when the form no longer shows it. */
    fun objectOf(editor: PropertyEditor): FormObject? =
        walk().firstOrNull { form -> form.editors.any { it === editor } }

    private fun nested(editor: PropertyEditor): List<FormObject> = when (editor) {
        is ClassEditor -> listOf(
            FormObject(editor.children, template[editor.fieldName] as? JsonObject ?: JsonObject(emptyMap())),
        )
        is NullableEditor -> listOfNotNull(editor.template?.let { FormObject(editor.children, it) })
        is ClassListEditor -> editor.items.map { FormObject(it.editors, it.original) }
        is SealedEditor -> listOf(FormObject(editor.children, editor.template))
        is SealedListEditor -> editor.items.map { FormObject(it.children, it.template) }
        is WorkerRoleProfilesEditor -> editor.slots.filter { it.enabled }.map { FormObject(it.editors, it.original) }
        else -> emptyList()
    }
}
