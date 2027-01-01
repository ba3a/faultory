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
sealed interface VisitorBehaviour : TunedNumbers {
    /** Stands on a free tile at most [distanceTiles] from its door. */
    @Serializable
    @SerialName("wait")
    data class WaitNearDoor(val distanceTiles: Int = 3) : VisitorBehaviour {
        override val numbers: Map<String, Number> get() = mapOf("distanceTiles" to distanceTiles)
    }

    /**
     * Brings beverages to a snack table near by, or else to a random worker at work, and leaves. A
     * guard who gets there first shows it out.
     */
    @Serializable
    @SerialName("hand-out")
    data class HandOut(
        /** How far from a worker the beverages go around; a snack table has a radius of its own. */
        val radiusTiles: Int = 2,
        /** How long it stays at a snack table. */
        val tableSeconds: Float = 8f,
        val tipsySeconds: Float = 20f,
        /** Replaces the chance that recipe and worker make together. */
        val tipsyDefectChance: Float = 0.6f,
        /** Multiplies the accuracy of a tipsy inspector. */
        val tipsyDetectionFactor: Float = 0.5f
    ) : VisitorBehaviour {
        override val numbers: Map<String, Number>
            get() = mapOf(
                "radiusTiles" to radiusTiles,
                "tableSeconds" to tableSeconds,
                "tipsySeconds" to tipsySeconds
            )
        override val shares: Map<String, Float>
            get() = mapOf(
                "tipsyDefectChance" to tipsyDefectChance,
                "tipsyDetectionFactor" to tipsyDetectionFactor
            )
    }

    /**
     * Sits on a random machine, which halts it, or on a random belt tile, then on the next. A free
     * cardboard box near by goes before any other seat.
     */
    @Serializable
    @SerialName("sit-around")
    data class SitAround(
        /** How long it stays on one seat; a cardboard box has a time of its own. */
        val sitSeconds: Float = 15f
    ) : VisitorBehaviour {
        override val numbers: Map<String, Number> get() = mapOf("sitSeconds" to sitSeconds)
    }

    /**
     * Walks to the nearest violation, writes it up and looks for the next one. Workers near by go by
     * the book. It leaves early when it finds nothing.
     */
    @Serializable
    @SerialName("inspect")
    data class Inspect(
        /** How far from it workers are slower. */
        val radiusTiles: Int = 5,
        /** Multiplies the speed of a worker who goes by the book. */
        val speedFactor: Float = 0.5f,
        val writeUpSeconds: Float = 6f,
        /** How much longer each write-up makes the visit. */
        val extraSeconds: Float = 6f,
        /** How long it looks for a violation before it leaves. */
        val patienceSeconds: Float = 15f,
        /** How far it walks at a time while it looks. */
        val strollTiles: Int = 8
    ) : VisitorBehaviour {
        override val numbers: Map<String, Number>
            get() = mapOf(
                "radiusTiles" to radiusTiles,
                "writeUpSeconds" to writeUpSeconds,
                "extraSeconds" to extraSeconds,
                "patienceSeconds" to patienceSeconds,
                "strollTiles" to strollTiles
            )
        override val shares: Map<String, Float> get() = mapOf("speedFactor" to speedFactor)
    }

    /**
     * Takes a random worker near by out of the shop for a while, and leaves with them. A staffed
     * paperwork desk holds it up, and it ignores whoever wears a costume.
     */
    @Serializable
    @SerialName("take-away")
    data class TakeAway(
        /** How far it looks for a worker, or for a machine whose papers it can check. */
        val radiusTiles: Int = 8,
        /** How long the worker stays away, counted from the door. */
        val absenceSeconds: Float = 25f,
        /** How long it looks for a worker before it leaves. */
        val patienceSeconds: Float = 20f,
        /** How far it walks at a time while it looks. */
        val strollTiles: Int = 6,
        val paperCheckChance: Float = 0.3f,
        val paperCheckSeconds: Float = 3f
    ) : VisitorBehaviour {
        override val numbers: Map<String, Number>
            get() = mapOf(
                "radiusTiles" to radiusTiles,
                "absenceSeconds" to absenceSeconds,
                "patienceSeconds" to patienceSeconds,
                "strollTiles" to strollTiles,
                "paperCheckSeconds" to paperCheckSeconds
            )
        override val shares: Map<String, Float> get() = mapOf("paperCheckChance" to paperCheckChance)
    }

    /** Walks to the nearest machine, breaks it and goes on to the next, until it has broken enough. */
    @Serializable
    @SerialName("break-machines")
    data class BreakMachines(
        val breakSeconds: Float = 4f,
        /** How many machines it breaks before it leaves. */
        val machineLimit: Int = 2,
        /** How far it walks at a time while it can reach no machine. */
        val strollTiles: Int = 6
    ) : VisitorBehaviour {
        override val numbers: Map<String, Number>
            get() = mapOf(
                "breakSeconds" to breakSeconds,
                "machineLimit" to machineLimit,
                "strollTiles" to strollTiles
            )
    }
}
