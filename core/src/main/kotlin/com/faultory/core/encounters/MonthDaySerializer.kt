package com.faultory.core.encounters

import java.time.DateTimeException
import java.time.MonthDay
import java.time.format.DateTimeFormatter
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** A day of the year written as `MM-dd`. */
object MonthDaySerializer : KSerializer<MonthDay> {
    private val format = DateTimeFormatter.ofPattern("MM-dd")

    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.faultory.core.encounters.MonthDay", PrimitiveKind.STRING)

    fun parseOrNull(raw: String): MonthDay? = try {
        MonthDay.parse(raw, format)
    } catch (_: DateTimeException) {
        null
    }

    override fun serialize(encoder: Encoder, value: MonthDay) = encoder.encodeString(value.format(format))

    override fun deserialize(decoder: Decoder): MonthDay {
        val raw = decoder.decodeString()
        return parseOrNull(raw) ?: throw SerializationException("'$raw' is not a date of the form MM-dd")
    }
}
