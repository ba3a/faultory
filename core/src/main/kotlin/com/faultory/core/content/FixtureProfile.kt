package com.faultory.core.content

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What a [MachineType.FIXTURE] does on the floor, with the numbers that tune it. */
@Serializable
sealed interface FixtureProfile {
    /** Every number of the profile by its field name. Each one must be positive. */
    val numbers: Map<String, Number>

    /** Acts on whoever is at most [radiusTiles] from it. */
    @Serializable
    @SerialName("area")
    data class Area(val radiusTiles: Int = 3) : FixtureProfile {
        override val numbers: Map<String, Number> get() = mapOf("radiusTiles" to radiusTiles)
    }
}

/** The [FixtureProfile.numbers] that break the rule, for the editor and the balance tools. */
fun FixtureProfile.numbersNotPositive(): Map<String, Number> = numbers.filterValues { it.toDouble() <= 0.0 }
