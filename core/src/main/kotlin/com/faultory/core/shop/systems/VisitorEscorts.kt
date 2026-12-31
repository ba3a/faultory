package com.faultory.core.shop.systems

import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.shop.VisitorPhase
import com.faultory.core.shop.VisitorState

/** Which visitors the guards may stop, and which guard walks with which visitor. */
internal class VisitorEscorts(private val roster: VisitorRoster, private val schedule: WaveSchedule) {
    /** The friends who have not handed anything out yet, by worker id. */
    fun atLarge(): Map<String, VisitorState> = roster.visitors
        .filter {
            it.phase == VisitorPhase.ARRIVING &&
                schedule.visitorsById[it.kindId]?.behaviour is VisitorBehaviour.HandOut
        }
        .associateBy { it.workerId }

    /** [VisitorSystem] shows the visitor out and then frees the guard. */
    fun begin(visitor: VisitorState, guardId: String) = roster.put(visitor.leaving().copy(escortId = guardId))

    fun isEscortedBy(visitorId: String, guardId: String): Boolean =
        roster.visitors.any { it.workerId == visitorId && it.escortId == guardId }
}
