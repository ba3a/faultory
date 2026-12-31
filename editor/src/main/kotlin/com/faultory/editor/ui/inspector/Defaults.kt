package com.faultory.editor.ui.inspector

import com.faultory.core.content.FixtureProfile
import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.WaveContent
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.EncounterEffect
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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.serializer

object Defaults {

    /** The discriminator of a sealed value. */
    const val TYPE = "type"

    private class Sealed<T>(val serializer: KSerializer<T>, private val fallbackValue: T) {
        fun fallback(): JsonObject = EditorJson.instance.encodeToJsonElement(serializer, fallbackValue).jsonObject

        /** [json] with every field the subtype defaults written out. */
        fun complete(json: JsonObject): JsonObject = EditorJson.instance
            .encodeToJsonElement(serializer, EditorJson.instance.decodeFromJsonElement(serializer, json))
            .jsonObject
    }

    /** The sealed types a form can edit, each with the value it starts from. */
    private val sealedTypes: Map<String, Sealed<*>> = listOf(
        Sealed(Condition.serializer(), Condition.Always),
        Sealed(EncounterEffect.serializer(), EncounterEffect.MarkTriggered),
        Sealed(VisitorBehaviour.serializer(), VisitorBehaviour.WaitNearDoor()),
        Sealed(FixtureProfile.serializer(), FixtureProfile.Area()),
        Sealed(WaveContent.serializer(), WaveContent.Visitors(emptyList())),
    ).associateBy { it.serializer.descriptor.serialName }

    private fun sealedType(descriptor: SerialDescriptor): Sealed<*> {
        val name = descriptor.serialName.removeSuffix("?")
        return requireNotNull(sealedTypes[name]) { "No default for $name" }
    }

    fun fallback(descriptor: SerialDescriptor): JsonObject = sealedType(descriptor).fallback()

    /** The subtypes of the sealed [descriptor] by their discriminator. */
    @OptIn(ExperimentalSerializationApi::class)
    fun subtypes(descriptor: SerialDescriptor): Map<String, SerialDescriptor> {
        val value = descriptor.getElementDescriptor(1)
        return (0 until value.elementsCount).associate { value.getElementName(it) to value.getElementDescriptor(it) }
    }

    /** A new value of the subtype [type]: its own defaults, and blanks for what has none. */
    fun blank(descriptor: SerialDescriptor, type: String): JsonObject {
        val required = blanksOf(subtypes(descriptor).getValue(type))
        return sealedType(descriptor).complete(JsonObject(mapOf(TYPE to JsonPrimitive(type)) + required))
    }

    /** A blank for every field of the class [descriptor] that has no default of its own. */
    @OptIn(ExperimentalSerializationApi::class)
    private fun blanksOf(descriptor: SerialDescriptor): Map<String, JsonElement> = (0 until descriptor.elementsCount)
        .filterNot(descriptor::isElementOptional)
        .associate { descriptor.getElementName(it) to defaultJsonElement(descriptor.getElementDescriptor(it)) }

    @OptIn(ExperimentalSerializationApi::class)
    fun defaultJsonElement(descriptor: SerialDescriptor): JsonElement {
        if (descriptor.isNullable) return JsonNull
        return when (descriptor.kind) {
            PrimitiveKind.STRING -> defaultString(descriptor)
            PrimitiveKind.INT -> JsonPrimitive(0)
            PrimitiveKind.LONG -> JsonPrimitive(0L)
            PrimitiveKind.FLOAT, PrimitiveKind.DOUBLE -> JsonPrimitive(0.0)
            PrimitiveKind.BOOLEAN -> JsonPrimitive(false)
            SerialKind.ENUM -> {
                if (descriptor.elementsCount > 0) JsonPrimitive(descriptor.getElementName(0))
                else JsonPrimitive("")
            }
            StructureKind.LIST -> JsonArray(emptyList())
            StructureKind.CLASS -> defaultJsonObject(descriptor)
            PolymorphicKind.SEALED -> fallback(descriptor)
            else -> JsonNull
        }
    }

    /** A date has no empty value. */
    @OptIn(ExperimentalSerializationApi::class)
    private fun defaultString(descriptor: SerialDescriptor): JsonPrimitive = JsonPrimitive(
        if (descriptor.serialName == MonthDaySerializer.descriptor.serialName) "01-01" else ""
    )

    /** A new value of the class [descriptor]: its own defaults, and blanks for what has none. */
    fun defaultJsonObject(descriptor: SerialDescriptor): JsonObject {
        val serializer = serializerOf(descriptor)
        val value = EditorJson.instance.decodeFromJsonElement(serializer, JsonObject(blanksOf(descriptor)))
        return EditorJson.instance.encodeToJsonElement(serializer, value).jsonObject
    }

    /**
     * Only the class itself knows its defaults; a descriptor names it, but writes the name of a nested
     * class with dots.
     */
    @OptIn(ExperimentalSerializationApi::class)
    private fun serializerOf(descriptor: SerialDescriptor): KSerializer<Any> {
        val name = descriptor.serialName.removeSuffix("?")
        val owner = generateSequence(name) { it.replaceLast('.', '$') }
            .firstNotNullOfOrNull { runCatching { Class.forName(it) }.getOrNull() }
        return serializer(requireNotNull(owner) { "No class for $name" })
    }

    private fun String.replaceLast(old: Char, new: Char): String? =
        lastIndexOf(old).takeIf { it >= 0 }?.let { replaceRange(it, it + 1, new.toString()) }
}
