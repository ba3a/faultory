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
            val editor = editorFor(ownerChain, name, elementDescriptor, value) ?: continue
            editors += editor
        }
        return editors
    }

    private fun editorFor(
        ownerChain: List<SerialDescriptor>,
        name: String,
        descriptor: SerialDescriptor,
        value: JsonElement?,
    ): PropertyEditor? {
        val idReferenceTarget = IdReferenceRegistry.lookupByDescriptors(ownerChain, name)
        if (idReferenceTarget != null) {
            val referenceEditor = idReferenceEditorFor(name, descriptor, value, idReferenceTarget)
            if (referenceEditor != null) return referenceEditor
        }

        if (descriptor.isNullable) optionalEditorFor(name, descriptor, value)?.let { return it }

        if (descriptor.isNullable && value is JsonNull) {
            val inflate: (() -> NullableEditor.Inflated)? =
                if (descriptor.kind == StructureKind.CLASS) {
                    {
                        val template = Defaults.defaultJsonObject(descriptor)
                        val children = editorsFrom(ownerChain + descriptor, template)
                        NullableEditor.Inflated(template, children)
                    }
                } else {
                    null
                }
            return NullableEditor(name, inflate)
        }
        val primitive = value as? JsonPrimitive
        return when (descriptor.kind) {
            PolymorphicKind.SEALED -> (value as? JsonObject)?.let { sealedEditorFor(name, descriptor, it) }
            PrimitiveKind.STRING -> stringEditorFor(name, descriptor, primitive?.content.orEmpty())
            PrimitiveKind.INT -> IntEditor(name, primitive?.intOrZero() ?: 0)
            PrimitiveKind.LONG -> LongEditor(name, primitive?.longOrZero() ?: 0L)
            PrimitiveKind.FLOAT, PrimitiveKind.DOUBLE -> FloatEditor(name, primitive?.floatOrZero() ?: 0f)
            PrimitiveKind.BOOLEAN -> BooleanEditor(name, primitive?.booleanOrNull ?: false)
            SerialKind.ENUM -> EnumEditor(
                fieldName = name,
                value = primitive?.content ?: "",
                options = (0 until descriptor.elementsCount).map(descriptor::getElementName),
            )
            StructureKind.CLASS -> {
                val obj = value as? JsonObject ?: return null
                ClassEditor(name, editorsFrom(ownerChain + descriptor, obj))
            }
            StructureKind.LIST -> {
                val elementDescriptor = descriptor.getElementDescriptor(0)
                when (elementDescriptor.kind) {
                    PolymorphicKind.SEALED -> sealedListEditorFor(name, elementDescriptor, value)
                    PrimitiveKind.STRING -> {
                        val array = value as? JsonArray
                        val values = array
                            ?.map { (it as? JsonPrimitive)?.content.orEmpty() }
                            ?.toMutableList()
                            ?: mutableListOf()
                        StringListEditor(name, values)
                    }
                    StructureKind.CLASS -> {
                        val array = value as? JsonArray
                        val elementChain = ownerChain + elementDescriptor
                        val items = (array ?: JsonArray(emptyList()))
                            .mapNotNull { it as? JsonObject }
                            .map { obj ->
                                ClassListEditor.Item(
                                    original = obj,
                                    editors = editorsFrom(elementChain, obj),
                                )
                            }
                        val template = Defaults.defaultJsonObject(elementDescriptor)
                        ClassListEditor(
                            fieldName = name,
                            template = template,
                            newItemEditors = { editorsFrom(elementChain, template) },
                            initialItems = items,
                        )
                    }
                    else -> null
                }
            }
            else -> null
        }
    }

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

    /** The type box and fields of the sealed [value]; its subtype starts a new owner chain. */
    @OptIn(ExperimentalSerializationApi::class)
    private fun sealedEditorFor(name: String, descriptor: SerialDescriptor, value: JsonObject): SealedEditor {
        val subtypes = Defaults.subtypes(descriptor)
        fun form(json: JsonObject): SealedEditor.Form {
            val type = json.getValue(Defaults.TYPE).jsonPrimitive.content
            return SealedEditor.Form(type, json, editorsFrom(subtypes.getValue(type), json))
        }
        return SealedEditor(name, subtypes.keys.toList(), form(value)) { type, current ->
            form(retype(subtypes, current, Defaults.blank(descriptor, type)))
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
