package com.faultory.core.shop.systems

import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.shop.TipsyWorker

/**
 * Owns the workers who had a beverage and what that does to their work. It holds no rules and
 * publishes nothing: [FriendSystem] adds to it and [TipsySystem] sobers them up.
 */
internal class TipsyWorkers(
    private val schedule: WaveSchedule,
    saved: List<TipsyWorker> = emptyList()
) : WorkerConditions {
    private val rows = saved.associateByTo(LinkedHashMap()) { it.workerId }

    val all: Collection<TipsyWorker> get() = rows.values

    operator fun contains(workerId: String): Boolean = workerId in rows

    /** Adds or replaces the row of this worker. */
    fun put(worker: TipsyWorker) {
        rows[worker.workerId] = worker
    }

    fun remove(workerId: String) {
        rows.remove(workerId)
    }

    override fun conditionOf(workerId: String): WorkerCondition {
        val kindId = rows[workerId]?.kindId ?: return WorkerCondition.NONE
        // A kind that is no longer authored leaves its guests sober.
        val beverage = schedule.visitorsById[kindId]?.behaviour as? VisitorBehaviour.HandOut
            ?: return WorkerCondition.NONE
        return WorkerCondition(
            fixedDefectChance = beverage.tipsyDefectChance,
            canSabotage = false,
            detectionFactor = beverage.tipsyDetectionFactor
        )
    }

    /** Ids can be issued again after a reload, so a worker who is gone from the floor is left out. */
    fun snapshot(isOnFloor: (String) -> Boolean): List<TipsyWorker> = rows.values.filter { isOnFloor(it.workerId) }
}
