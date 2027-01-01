package com.faultory.core.shop.systems

import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.shop.VisitorPhase
import com.faultory.core.shop.VisitorState

/** Which visitors are agents. [AgentSystem] moves them. */
internal class Agents(private val roster: VisitorRoster, private val schedule: WaveSchedule) {
    fun behaviourOf(visitor: VisitorState): VisitorBehaviour.TakeAway? =
        schedule.visitorsById[visitor.kindId]?.behaviour as? VisitorBehaviour.TakeAway

    /** Whether [workerId] is an agent who checks papers or fills in forms. */
    fun isWriting(workerId: String): Boolean = roster.visitors.any {
        it.workerId == workerId && it.phase == VisitorPhase.STAYING && behaviourOf(it) != null
    }
}
