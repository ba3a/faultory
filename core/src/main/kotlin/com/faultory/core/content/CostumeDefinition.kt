package com.faultory.core.content

import com.faultory.core.encounters.Condition
import kotlinx.serialization.Serializable

/** Something a hired worker can wear. Every level sells it once its condition holds, so no level lists it. */
@Serializable
data class CostumeDefinition(
    val id: String,
    val price: Int,
    /** Multiplies the speed of the wearer's production and inspections. */
    val speedFactor: Float,
    val unlockCondition: Condition = Condition.Always
)
