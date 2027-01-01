package com.faultory.core.shop.systems

/** How the state a worker is in changes its work. The defaults change nothing. */
internal data class WorkerCondition(
    /** Multiplies the progress of the worker's production and inspections. */
    val speedFactor: Float = 1f,
    /** Replaces the chance that recipe and worker make together; null leaves it as it is. */
    val fixedDefectChance: Float? = null,
    val canSabotage: Boolean = true,
    /** Multiplies the accuracy of the worker's inspections. */
    val detectionFactor: Float = 1f
) {
    companion object {
        val NONE = WorkerCondition()
    }
}

/** Answers for each worker. Whoever asks does not learn why the worker is in that condition. */
internal fun interface WorkerConditions {
    fun conditionOf(workerId: String): WorkerCondition

    companion object {
        val NONE = WorkerConditions { WorkerCondition.NONE }
    }
}

/** One answer from several sources: factors multiply, and any source can rule sabotage out. */
internal class CombinedConditions(private vararg val sources: WorkerConditions) : WorkerConditions {
    override fun conditionOf(workerId: String): WorkerCondition =
        sources.fold(WorkerCondition.NONE) { combined, source ->
            val next = source.conditionOf(workerId)
            WorkerCondition(
                speedFactor = combined.speedFactor * next.speedFactor,
                fixedDefectChance = combined.fixedDefectChance ?: next.fixedDefectChance,
                canSabotage = combined.canSabotage && next.canSabotage,
                detectionFactor = combined.detectionFactor * next.detectionFactor
            )
        }
}
