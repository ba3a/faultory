package com.faultory.core.content

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Every kind of visitor a wave can bring (`content/visitors.json`). */
@Serializable
data class VisitorCatalog(
    val visitors: List<VisitorDefinition> = emptyList()
)

@Serializable
data class VisitorDefinition(
    val id: String,
    /** The [WorkerProfile] that gives this kind its speed, skin and texts. */
    val workerId: String,
    /** How long a visitor stays, counted from the door; then it leaves. */
    val visitSeconds: Float,
    val behaviour: VisitorBehaviour = VisitorBehaviour.WaitNearDoor()
)

/** What a kind of visitor does on the floor, with the numbers that tune it. */
@Serializable
sealed interface VisitorBehaviour {
    /** Stands on a free tile at most [distanceTiles] from its door. */
    @Serializable
    @SerialName("wait")
    data class WaitNearDoor(val distanceTiles: Int = 3) : VisitorBehaviour
}
