package com.faultory.core.content

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What a [MachineType.FIXTURE] does on the floor, with the numbers that tune it. */
@Serializable
sealed interface FixtureProfile : TunedNumbers {
    /** Acts on whoever is at most [radiusTiles] from it. */
    @Serializable
    @SerialName("area")
    data class Area(val radiusTiles: Int = 3) : FixtureProfile {
        override val numbers: Map<String, Number> get() = mapOf("radiusTiles" to radiusTiles)
    }

    /**
     * Draws visitors with beverages from at most [radiusTiles] away; only workers at most
     * [effectRadiusTiles] from it get one there.
     */
    @Serializable
    @SerialName("snack-table")
    data class SnackTable(val radiusTiles: Int = 15, val effectRadiusTiles: Int = 2) : FixtureProfile {
        override val numbers: Map<String, Number>
            get() = mapOf("radiusTiles" to radiusTiles, "effectRadiusTiles" to effectRadiusTiles)
    }

    /** Nobody at most [radiusTiles] from it stays tipsy for more than [tipsySeconds]. */
    @Serializable
    @SerialName("coffee-machine")
    data class CoffeeMachine(val radiusTiles: Int = 3, val tipsySeconds: Float = 5f) : FixtureProfile {
        override val numbers: Map<String, Number>
            get() = mapOf("radiusTiles" to radiusTiles, "tipsySeconds" to tipsySeconds)
    }
}
