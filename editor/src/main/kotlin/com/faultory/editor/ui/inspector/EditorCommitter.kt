package com.faultory.editor.ui.inspector

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object EditorCommitter {

    fun commit(editors: List<PropertyEditor>, original: JsonObject): JsonObject {
        val merged = original.toMutableMap()
        for (editor in editors) {
            val name = editor.fieldName
            when (editor) {
                is StringEditor -> merged[name] = JsonPrimitive(editor.value)
                is IntEditor -> merged[name] = JsonPrimitive(editor.value)
                is LongEditor -> merged[name] = JsonPrimitive(editor.value)
                is FloatEditor -> merged[name] = JsonPrimitive(editor.value)
                is BooleanEditor -> merged[name] = JsonPrimitive(editor.value)
                is EnumEditor -> merged[name] = JsonPrimitive(editor.value)
                is NullableEditor -> {
                    val template = editor.template
                    merged[name] = if (template == null) JsonNull else commit(editor.children, template)
                }
                is ClassEditor -> {
                    val childOriginal = original[name] as? JsonObject ?: JsonObject(emptyMap())
                    merged[name] = commit(editor.children, childOriginal)
                }
                is StringListEditor -> merged[name] = JsonArray(editor.values.map { JsonPrimitive(it) })
                is OptionalEditor -> merged[name] = editor.toJson()
                is IdReferenceEditor -> merged[name] =
                    if (editor.isNullable && editor.value.isEmpty()) JsonNull else JsonPrimitive(editor.value)
                is IdReferenceListEditor -> merged[name] =
                    if (editor.isNullable && editor.values.isEmpty() && original[name] !is JsonArray) {
                        JsonNull
                    } else {
                        JsonArray(editor.values.map { JsonPrimitive(it) })
                    }
                is ClassListEditor -> merged[name] = JsonArray(
                    editor.items.map { commit(it.editors, it.original) }
                )
                is WorkerRoleProfilesEditor -> merged[name] = editor.toJsonArray()
                is DateEditor -> merged[name] = JsonPrimitive(editor.value)
                is SealedEditor -> merged[name] = editor.toJson()
                is SealedListEditor -> merged[name] = JsonArray(editor.items.map { it.toJson() })
                is LocalizableEditor -> { /* persisted via TranslationStore, not via the catalog JSON */ }
            }
        }
        return JsonObject(merged)
    }
}
