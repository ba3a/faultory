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
    @OptIn(ExperimentalSerializationApi::class)
    fun blank(descriptor: SerialDescriptor, type: String): JsonObject {
        val subtype = subtypes(descriptor).getValue(type)
        val required = (0 until subtype.elementsCount)
            .filterNot(subtype::isElementOptional)
            .associate { subtype.getElementName(it) to defaultJsonElement(subtype.getElementDescriptor(it)) }
        return sealedType(descriptor).complete(JsonObject(mapOf(TYPE to JsonPrimitive(type)) + required))
    }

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

    fun defaultJsonObject(descriptor: SerialDescriptor): JsonObject {
        val map = linkedMapOf<String, JsonElement>()
        for (i in 0 until descriptor.elementsCount) {
            val name = descriptor.getElementName(i)
            val child = descriptor.getElementDescriptor(i)
            map[name] = defaultJsonElement(child)
        }
        return JsonObject(map)
    }
}
