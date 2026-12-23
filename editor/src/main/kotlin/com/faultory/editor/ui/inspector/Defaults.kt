package com.faultory.editor.ui.inspector

import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.MonthDaySerializer
import com.faultory.editor.repository.EditorJson
import kotlinx.serialization.ExperimentalSerializationApi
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

object Defaults {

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
            // A new stage needs some condition; the form cannot edit one yet.
            PolymorphicKind.SEALED ->
                if (descriptor.serialName == Condition.serializer().descriptor.serialName) {
                    EditorJson.instance.encodeToJsonElement(Condition.serializer(), Condition.Always)
                } else {
                    JsonNull
                }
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
