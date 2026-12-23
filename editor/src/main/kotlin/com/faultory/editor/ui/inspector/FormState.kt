package com.faultory.editor.ui.inspector

import com.faultory.core.encounters.MonthDaySerializer
import com.faultory.editor.repository.EditorJson
import com.faultory.editor.validation.Severity
import com.faultory.editor.validation.ValidationIssue
import kotlinx.serialization.KSerializer
import java.util.Collections
import java.util.IdentityHashMap

/**
 * What the open form holds that the document cannot take: texts that do not parse, and a value that
 * does not decode. The document keeps its last valid value while the form keeps these.
 */
class FormState {
    private val rejected = IdentityHashMap<PropertyEditor, String>()
    private var decodeFailure: String? = null

    val isInvalid: Boolean get() = decodeFailure != null || rejected.isNotEmpty()

    val issues: List<ValidationIssue>
        get() = rejected.map { (editor, text) ->
            ValidationIssue(Severity.ERROR, "'$text' is not ${expected(editor)}", fieldName = editor.fieldName)
        } + listOfNotNull(decodeFailure?.let { ValidationIssue(Severity.ERROR, it) })

    /** The text of [editor] that did not parse, which its field has to keep showing. */
    fun rejectedText(editor: PropertyEditor): String? = rejected[editor]

    /** Takes [text] into [editor]. True when the value changed, or whether it is valid did. */
    fun type(editor: PropertyEditor, text: String): Boolean {
        if (!parses(editor, text)) return rejected.put(editor, text) != text
        val wasRejected = rejected.remove(editor) != null
        return store(editor, text) || wasRejected
    }

    /** Hands the value of [form] to [commit], or keeps the reason why it does not decode. */
    fun <T> submit(serializer: KSerializer<T>, form: FormObject, commit: (T) -> Unit) {
        forgetRemoved(form)
        val value = try {
            EditorJson.instance.decodeFromJsonElement(serializer, form.json())
        } catch (failure: IllegalArgumentException) {
            decodeFailure = failure.message ?: failure.toString()
            return
        } catch (failure: IllegalStateException) {
            decodeFailure = failure.message ?: failure.toString()
            return
        }
        decodeFailure = null
        commit(value)
    }

    fun clear() {
        rejected.clear()
        decodeFailure = null
    }

    private fun forgetRemoved(form: FormObject) {
        val shown = Collections.newSetFromMap(IdentityHashMap<PropertyEditor, Boolean>())
        form.walk().forEach { shown.addAll(it.editors) }
        rejected.keys.toList().filterNot { it in shown }.forEach { rejected.remove(it) }
    }

    private fun parses(editor: PropertyEditor, text: String): Boolean = when (editor) {
        is IntEditor -> text.toIntOrNull() != null
        is LongEditor -> text.toLongOrNull() != null
        is FloatEditor -> text.toFloatOrNull() != null
        is DateEditor -> MonthDaySerializer.parseOrNull(text) != null
        is OptionalEditor -> editor.parses(text)
        else -> true
    }

    private fun store(editor: PropertyEditor, text: String): Boolean {
        val before = EditorCommitter.commit(listOf(editor), EMPTY)
        when (editor) {
            is StringEditor -> editor.value = text
            is IntEditor -> editor.value = text.toInt()
            is LongEditor -> editor.value = text.toLong()
            is FloatEditor -> editor.value = text.toFloat()
            is DateEditor -> editor.value = text
            is OptionalEditor -> editor.apply(text)
            else -> error("Field '${editor.fieldName}' is not typed")
        }
        return EditorCommitter.commit(listOf(editor), EMPTY) != before
    }

    private fun expected(editor: PropertyEditor): String = when (editor) {
        is DateEditor -> "a day written MM-dd"
        is FloatEditor -> "a number"
        is OptionalEditor -> if (editor.kind == OptionalEditor.Kind.FLOAT) "a number" else "a whole number"
        else -> "a whole number"
    }

    private companion object {
        val EMPTY = kotlinx.serialization.json.JsonObject(emptyMap())
    }
}
