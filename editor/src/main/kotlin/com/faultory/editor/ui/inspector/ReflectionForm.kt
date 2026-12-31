package com.faultory.editor.ui.inspector

import com.faultory.core.encounters.MonthDaySerializer
import com.faultory.editor.repository.EditorJson
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.serializer

object ReflectionForm {

    inline fun <reified T : Any> editorsFor(instance: T): List<PropertyEditor> {
        val serializer = serializer<T>()
        return editorsFor(serializer, instance)
    }

    fun <T> editorsFor(serializer: KSerializer<T>, instance: T): List<PropertyEditor> {
        val element = EditorJson.instance.encodeToJsonElement(serializer, instance)
        return editorsFrom(listOf(serializer.descriptor), element.jsonObject)
    }

    fun editorsFrom(descriptor: SerialDescriptor, json: JsonObject): List<PropertyEditor> {
        return editorsFrom(listOf(descriptor), json)
    }

    fun editorsFrom(ownerChain: List<SerialDescriptor>, json: JsonObject): List<PropertyEditor> {
        val current = ownerChain.last()
        val editors = mutableListOf<PropertyEditor>()
        for (index in 0 until current.elementsCount) {
            val name = current.getElementName(index)
            val elementDescriptor = current.getElementDescriptor(index)
            val value = json[name]
            val editor = editorFor(ownerChain, name, elementDescriptor, value)
            editors += if (ColorFieldRegistry.isColor(ownerChain, name)) asColor(editor) else editor
        }
        return editors
    }

    private fun asColor(editor: PropertyEditor): PropertyEditor = when (editor) {
        is StringEditor -> editor.copy(isColor = true)
        is StringListEditor -> editor.copy(isColor = true)
        else -> editor
    }

    /** Fails on a field it has no editor for: a dropped field would be invisible to the author. */
    private fun editorFor(
        ownerChain: List<SerialDescriptor>,
        name: String,
        descriptor: SerialDescriptor,
        value: JsonElement?,
    ): PropertyEditor {
        val idReferenceTarget = IdReferenceRegistry.lookupByDescriptors(ownerChain, name)
        if (idReferenceTarget != null) {
            val referenceEditor = idReferenceEditorFor(name, descriptor, value, idReferenceTarget)
            if (referenceEditor != null) return referenceEditor
        }

        if (descriptor.isNullable) editorOrNoneFor(ownerChain, name, descriptor, value)?.let { return it }
        if (descriptor.isNullable && value is JsonNull) unsupported(ownerChain, name, descriptor)
        return when (descriptor.kind) {
            PolymorphicKind.SEALED -> sealedEditorFor(name, descriptor, objectOf(name, value))
            StructureKind.CLASS ->
                ClassEditor(name, editorsFrom(ownerChain + descriptor, objectOf(name, value)))
            StructureKind.LIST -> listEditorFor(ownerChain, name, descriptor, value as? JsonArray)
            else -> primitiveEditorFor(name, descriptor, value as? JsonPrimitive)
        } ?: unsupported(ownerChain, name, descriptor)
    }

    /** The editor of a field that may be null, or null for a kind that has no such editor. */
    private fun editorOrNoneFor(
        ownerChain: List<SerialDescriptor>,
        name: String,
        descriptor: SerialDescriptor,
        value: JsonElement?,
    ): PropertyEditor? = when (descriptor.kind) {
        StructureKind.CLASS -> nullableEditorFor(ownerChain + descriptor, name, descriptor, value as? JsonObject)
        PolymorphicKind.SEALED -> sealedEditorFor(name, descriptor, value as? JsonObject)
        else -> optionalEditorFor(name, descriptor, value)
    }

    private fun nullableEditorFor(
        chain: List<SerialDescriptor>,
        name: String,
        descriptor: SerialDescriptor,
        value: JsonObject?,
    ): NullableEditor {
        fun inflated(json: JsonObject) = NullableEditor.Inflated(json, editorsFrom(chain, json))
        return NullableEditor(name, value?.let(::inflated)) { inflated(Defaults.defaultJsonObject(descriptor)) }
    }

    /** The editor of one plain value, or null for a kind that is not one. */
    private fun primitiveEditorFor(name: String, descriptor: SerialDescriptor, value: JsonPrimitive?): PropertyEditor? =
        when (descriptor.kind) {
            PrimitiveKind.STRING -> stringEditorFor(name, descriptor, value?.content.orEmpty())
            PrimitiveKind.INT -> IntEditor(name, value?.intOrZero() ?: 0)
            PrimitiveKind.LONG -> LongEditor(name, value?.longOrZero() ?: 0L)
            PrimitiveKind.FLOAT, PrimitiveKind.DOUBLE -> FloatEditor(name, value?.floatOrZero() ?: 0f)
            PrimitiveKind.BOOLEAN -> BooleanEditor(name, value?.booleanOrNull ?: false)
            SerialKind.ENUM -> EnumEditor(
                fieldName = name,
                value = value?.content.orEmpty(),
                options = (0 until descriptor.elementsCount).map(descriptor::getElementName),
            )
            else -> null
        }

    /** The editor of a list of texts, objects or sealed values; null for any other list. */
    private fun listEditorFor(
        ownerChain: List<SerialDescriptor>,
        name: String,
        descriptor: SerialDescriptor,
        value: JsonArray?,
    ): PropertyEditor? {
        val elementDescriptor = descriptor.getElementDescriptor(0)
        return when (elementDescriptor.kind) {
            PolymorphicKind.SEALED -> sealedListEditorFor(name, elementDescriptor, value)
            PrimitiveKind.STRING -> {
                val texts = value.orEmpty().map { (it as? JsonPrimitive)?.content.orEmpty() }
                StringListEditor(name, texts.toMutableList())
            }
            StructureKind.CLASS -> {
                val elementChain = ownerChain + elementDescriptor
                val template = Defaults.defaultJsonObject(elementDescriptor)
                ClassListEditor(
                    fieldName = name,
                    template = template,
                    newItemEditors = { editorsFrom(elementChain, template) },
                    initialItems = value.orEmpty().mapNotNull { it as? JsonObject }.map { item ->
                        ClassListEditor.Item(original = item, editors = editorsFrom(elementChain, item))
                    },
                )
            }
            else -> null
        }
    }

    private fun objectOf(name: String, value: JsonElement?): JsonObject =
        requireNotNull(value as? JsonObject) { "Field '$name' has no value to edit" }

    private fun unsupported(ownerChain: List<SerialDescriptor>, name: String, descriptor: SerialDescriptor): Nothing =
        error("The form has no editor for ${ownerChain.last().serialName}.$name (${descriptor.serialName})")

    private fun stringEditorFor(name: String, descriptor: SerialDescriptor, value: String): PropertyEditor =
        if (descriptor.serialName == MonthDaySerializer.descriptor.serialName) {
            DateEditor(name, value)
        } else {
            StringEditor(name, value)
        }

    private fun sealedListEditorFor(
        name: String,
        elementDescriptor: SerialDescriptor,
        value: JsonElement?,
    ): SealedListEditor {
        fun item(json: JsonObject) = sealedEditorFor("", elementDescriptor, json)
        return SealedListEditor(
            fieldName = name,
            newItem = { item(Defaults.fallback(elementDescriptor)) },
            initialItems = (value as? JsonArray).orEmpty().map { item(it.jsonObject) },
        )
    }

    /** The type box and fields of the sealed [value], or null; its subtype starts a new owner chain. */
    @OptIn(ExperimentalSerializationApi::class)
    private fun sealedEditorFor(name: String, descriptor: SerialDescriptor, value: JsonObject?): SealedEditor {
        val subtypes = Defaults.subtypes(descriptor)
        val none = SealedEditor.Form(SealedEditor.NONE, template = null, children = emptyList())
        fun form(json: JsonObject): SealedEditor.Form {
            val type = json.getValue(Defaults.TYPE).jsonPrimitive.content
            return SealedEditor.Form(type, json, editorsFrom(subtypes.getValue(type), json))
        }
        val options = listOfNotNull(SealedEditor.NONE.takeIf { descriptor.isNullable }) + subtypes.keys
        return SealedEditor(name, options, value?.let(::form) ?: none) { type, current ->
            if (type == SealedEditor.NONE) return@SealedEditor none
            val blank = Defaults.blank(descriptor, type)
            form(current?.let { retype(subtypes, it, blank) } ?: blank)
        }
    }

    /** [blank] with the fields of [current] that its type has too, so that `and` keeps its operands as `or`. */
    @OptIn(ExperimentalSerializationApi::class)
    private fun retype(subtypes: Map<String, SerialDescriptor>, current: JsonObject, blank: JsonObject): JsonObject {
        fun fields(json: JsonObject): Map<String, String> {
            val descriptor = subtypes.getValue(json.getValue(Defaults.TYPE).jsonPrimitive.content)
            return (0 until descriptor.elementsCount).associate {
                descriptor.getElementName(it) to descriptor.getElementDescriptor(it).serialName
            }
        }
        val before = fields(current)
        val kept = fields(blank).filter { before[it.key] == it.value }.keys
        return JsonObject(blank + current.filterKeys { it in kept })
    }

    private fun optionalEditorFor(
        name: String,
        descriptor: SerialDescriptor,
        value: JsonElement?,
    ): OptionalEditor? {
        val (kind, options) = when (descriptor.kind) {
            PrimitiveKind.STRING -> OptionalEditor.Kind.TEXT to null
            PrimitiveKind.INT -> OptionalEditor.Kind.INT to null
            PrimitiveKind.LONG -> OptionalEditor.Kind.LONG to null
            PrimitiveKind.FLOAT, PrimitiveKind.DOUBLE -> OptionalEditor.Kind.FLOAT to null
            PrimitiveKind.BOOLEAN -> OptionalEditor.Kind.FLAG to listOf("true", "false")
            SerialKind.ENUM -> OptionalEditor.Kind.TEXT to
                (0 until descriptor.elementsCount).map(descriptor::getElementName)
            else -> return null
        }
        val text = (value as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content
        return OptionalEditor(name, text, kind, options)
    }

    private fun idReferenceEditorFor(
        name: String,
        descriptor: SerialDescriptor,
        value: JsonElement?,
        catalogType: CatalogType,
    ): PropertyEditor? {
        return when (descriptor.kind) {
            PrimitiveKind.STRING -> {
                val text = if (value is JsonNull || value == null) "" else (value as? JsonPrimitive)?.content.orEmpty()
                IdReferenceEditor(name, text, catalogType, descriptor.isNullable)
            }
            StructureKind.LIST -> {
                val elementDescriptor = descriptor.getElementDescriptor(0)
                if (elementDescriptor.kind != PrimitiveKind.STRING) return null
                val array = value as? JsonArray
                val values = array
                    ?.map { (it as? JsonPrimitive)?.content.orEmpty() }
                    ?.toMutableList()
                    ?: mutableListOf()
                IdReferenceListEditor(name, values, catalogType, descriptor.isNullable)
            }
            else -> null
        }
    }

    private fun JsonPrimitive.intOrZero(): Int = runCatching { int }.getOrDefault(0)
    private fun JsonPrimitive.longOrZero(): Long = runCatching { long }.getOrDefault(0L)
    private fun JsonPrimitive.floatOrZero(): Float = runCatching { float }.getOrDefault(0f)
}
