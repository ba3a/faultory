package com.faultory.core.shop.systems

import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.shop.VisitorPhase
import com.faultory.core.shop.VisitorState

/** Which visitors are protesters. [ProtesterSystem] moves them. */
internal class Protesters(private val roster: VisitorRoster, private val schedule: WaveSchedule) {
    fun behaviourOf(visitor: VisitorState): VisitorBehaviour.BreakMachines? =
        schedule.visitorsById[visitor.kindId]?.behaviour as? VisitorBehaviour.BreakMachines

    /** Whether [workerId] is a protester at work on a machine. */
    fun isBreaking(workerId: String): Boolean = roster.visitors.any {
        it.workerId == workerId && it.phase == VisitorPhase.STAYING && behaviourOf(it) != null
    }
}
