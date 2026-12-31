package com.faultory.editor.ui.inspector

import com.faultory.core.i18n.MessageKey
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.Objects

sealed interface PropertyEditor {
    val fieldName: String
}

data class StringEditor(
    override val fieldName: String,
    var value: String = "",
    val isColor: Boolean = false,
) : PropertyEditor

data class IntEditor(
    override val fieldName: String,
    var value: Int = 0,
) : PropertyEditor

data class LongEditor(
    override val fieldName: String,
    var value: Long = 0L,
) : PropertyEditor

data class FloatEditor(
    override val fieldName: String,
    var value: Float = 0f,
) : PropertyEditor

data class BooleanEditor(
    override val fieldName: String,
    var value: Boolean = false,
) : PropertyEditor

data class EnumEditor(
    override val fieldName: String,
    var value: String,
    val options: List<String>,
) : PropertyEditor

/**
 * A nullable number, text, flag or choice. A null [value] is edited as empty; with [options] it is
 * picked from them instead of typed.
 */
data class OptionalEditor(
    override val fieldName: String,
    var value: String?,
    val kind: Kind,
    val options: List<String>? = null,
) : PropertyEditor {
    enum class Kind { TEXT, INT, LONG, FLOAT, FLAG }

    fun parses(text: String): Boolean = text.isEmpty() || when (kind) {
        Kind.INT -> text.toIntOrNull() != null
        Kind.LONG -> text.toLongOrNull() != null
        Kind.FLOAT -> text.toFloatOrNull() != null
        Kind.TEXT, Kind.FLAG -> true
    }

    /** Takes [text] in; an unparseable or unchanged one is ignored. True when the value changed. */
    fun apply(text: String): Boolean {
        val next = text.takeIf { it.isNotEmpty() }
        if (!parses(text) || next == value) return false
        value = next
        return true
    }

    fun toJson(): JsonElement {
        val text = value ?: return JsonNull
        return when (kind) {
            Kind.INT -> JsonPrimitive(text.toInt())
            Kind.LONG -> JsonPrimitive(text.toLong())
            Kind.FLOAT -> JsonPrimitive(text.toFloat())
            Kind.FLAG -> JsonPrimitive(text.toBoolean())
            Kind.TEXT -> JsonPrimitive(text)
        }
    }
}

/** A day written `MM-dd`. [FormState] keeps a half-typed one out, so the value always decodes. */
data class DateEditor(
    override val fieldName: String,
    var value: String,
) : PropertyEditor

/**
 * A sealed value: its [type], picked from [options], and the editors of that type's fields. [open]
 * turns the value into another type. A nullable one also has the option [NONE], which commits null.
 */
class SealedEditor(
    override val fieldName: String,
    val options: List<String>,
    initial: Form,
    private val open: (type: String, current: JsonObject?) -> Form,
) : PropertyEditor {
    /** One type of the value: its JSON, which holds what the editors do not, and the editors. */
    data class Form(val type: String, val template: JsonObject?, val children: List<PropertyEditor>) {
        fun toJson(): JsonObject? = template?.let { EditorCommitter.commit(children, it) }
    }

    private var form = initial

    val type: String get() = form.type
    val children: List<PropertyEditor> get() = form.children
    val template: JsonObject? get() = form.template

    fun select(type: String): Boolean {
        if (type == this.type) return false
        form = open(type, form.toJson())
        return true
    }

    fun toJson(): JsonElement = form.toJson() ?: JsonNull

    companion object {
        const val NONE = "(none)"
    }
}

class SealedListEditor(
    override val fieldName: String,
    private val newItem: () -> SealedEditor,
    initialItems: List<SealedEditor>,
) : PropertyEditor {
    private val mutableItems = initialItems.toMutableList()

    val items: List<SealedEditor> get() = mutableItems

    fun add() {
        mutableItems += newItem()
    }

    fun removeAt(index: Int) {
        if (index in mutableItems.indices) mutableItems.removeAt(index)
    }

    fun move(from: Int, to: Int) {
        if (from == to || from !in mutableItems.indices || to !in mutableItems.indices) return
        val item = mutableItems.removeAt(from)
        mutableItems.add(to, item)
    }
}

/** An optional block: [open] fills an empty one with defaults. */
class NullableEditor(
    override val fieldName: String,
    initial: Inflated? = null,
    private val open: () -> Inflated,
) : PropertyEditor {
    data class Inflated(val template: JsonObject, val children: List<PropertyEditor>)

    private var inflated: Inflated? = initial

    val isNull: Boolean get() = inflated == null
    val template: JsonObject? get() = inflated?.template
    val children: List<PropertyEditor> get() = inflated?.children.orEmpty()

    fun inflate() {
        if (inflated == null) inflated = open()
    }

    fun clear() {
        inflated = null
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is NullableEditor) return false
        return fieldName == other.fieldName && isNull == other.isNull
    }

    override fun hashCode(): Int = Objects.hash(fieldName, isNull)

    override fun toString(): String = "NullableEditor(fieldName=$fieldName, isNull=$isNull)"
}

data class ClassEditor(
    override val fieldName: String,
    val children: List<PropertyEditor>,
) : PropertyEditor

data class StringListEditor(
    override val fieldName: String,
    val values: MutableList<String>,
    val isColor: Boolean = false,
) : PropertyEditor {
    fun add(value: String) {
        values.add(value)
    }

    fun removeAt(index: Int) {
        values.removeAt(index)
    }

    fun move(from: Int, to: Int) {
        if (from == to || from !in values.indices || to !in values.indices) return
        val item = values.removeAt(from)
        values.add(to, item)
    }
}

class ClassListEditor(
    override val fieldName: String,
    val template: JsonObject,
    val newItemEditors: () -> List<PropertyEditor>,
    initialItems: List<Item>,
) : PropertyEditor {

    data class Item(
        val original: JsonObject,
        val editors: List<PropertyEditor>,
    )

    private val mutableItems: MutableList<Item> = initialItems.toMutableList()

    val items: List<Item> get() = mutableItems

    fun add() {
        mutableItems += Item(original = template, editors = newItemEditors())
    }

    fun removeAt(index: Int) {
        if (index in mutableItems.indices) mutableItems.removeAt(index)
    }

    fun move(from: Int, to: Int) {
        if (from == to || from !in mutableItems.indices || to !in mutableItems.indices) return
        val item = mutableItems.removeAt(from)
        mutableItems.add(to, item)
    }
}

class LocalizableEditor(
    val messageKey: MessageKey,
    val category: String,
    val assetId: String,
) : PropertyEditor {
    override val fieldName: String get() = messageKey.path
}
