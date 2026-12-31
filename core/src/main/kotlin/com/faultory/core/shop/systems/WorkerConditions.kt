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
