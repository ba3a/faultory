package com.faultory.core.shop.systems

import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.shop.VisitorPhase
import com.faultory.core.shop.VisitorState

/**
 * Answers for each machine. A halted machine starts nothing, makes no progress and takes nothing in,
 * but what it has finished still leaves. Whoever asks does not learn why the machine is halted.
 */
internal fun interface MachineConditions {
    fun isHalted(machineId: String): Boolean

    companion object {
        val NONE = MachineConditions { false }
    }
}

/** The cats that sit somewhere, and what they sit on. [CatSystem] moves them. */
internal class SittingCats(private val roster: VisitorRoster, private val schedule: WaveSchedule) : MachineConditions {
    val all: List<VisitorState>
        get() = roster.visitors.filter {
            it.phase == VisitorPhase.STAYING &&
                schedule.visitorsById[it.kindId]?.behaviour is VisitorBehaviour.SitAround
        }

    /** The machine or box under the cat [workerId]; null for a cat on a belt and for any other worker. */
    fun seatOf(workerId: String): String? = all.firstOrNull { it.workerId == workerId }?.targetObjectId

    override fun isHalted(machineId: String): Boolean = all.any { it.targetObjectId == machineId }
}
