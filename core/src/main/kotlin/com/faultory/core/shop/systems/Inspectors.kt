package com.faultory.core.shop.systems

import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.VisitorPhase
import com.faultory.core.shop.manhattanDistanceTo

/** The inspectors on the floor, and what they do to the workers around them. [InspectorSystem] moves them. */
internal class Inspectors(
    private val roster: VisitorRoster,
    private val schedule: WaveSchedule,
    private val objects: PlacedObjectReads
) : WorkerConditions {
    /** A worker works by the book while an inspector is near; a second inspector changes nothing. */
    override fun conditionOf(workerId: String): WorkerCondition {
        if (roster.visitors.isEmpty()) return WorkerCondition.NONE
        val worker = objects.findObjectById(workerId) as? PlacedShopObject.Worker ?: return WorkerCondition.NONE
        val speedFactor = roster.visitors.mapNotNull { visitor ->
            val behaviour = behaviourOf(visitor.kindId) ?: return@mapNotNull null
            val inspector = objects.findObjectById(visitor.workerId) ?: return@mapNotNull null
            val isNear = inspector.position.manhattanDistanceTo(worker.position) <= behaviour.radiusTiles
            behaviour.speedFactor.takeIf { isNear }
        }.minOrNull()
        return speedFactor?.let { WorkerCondition(speedFactor = it) } ?: WorkerCondition.NONE
    }

    fun isWriting(workerId: String): Boolean = roster.visitors.any {
        it.workerId == workerId && it.phase == VisitorPhase.STAYING && behaviourOf(it.kindId) != null
    }

    private fun behaviourOf(kindId: String): VisitorBehaviour.Inspect? =
        schedule.visitorsById[kindId]?.behaviour as? VisitorBehaviour.Inspect
}
