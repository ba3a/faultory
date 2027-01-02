package com.faultory.core.shop.systems

import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.shop.PlacedShopObject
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

/** One answer from several sources: any of them halts a machine. */
internal class CombinedMachineConditions(private vararg val sources: MachineConditions) : MachineConditions {
    override fun isHalted(machineId: String): Boolean = sources.any { it.isHalted(machineId) }
}

/** A broken machine stands still until its repair is done. */
internal class BrokenMachines(private val objects: PlacedObjectReads) : MachineConditions {
    override fun isHalted(machineId: String): Boolean =
        (objects.findObjectById(machineId) as? PlacedShopObject.Machine)?.isBroken == true
}

/** A machine that somebody goes through does nothing else meanwhile. */
internal class OccupiedMachines(private val absentWorkers: AbsentWorkers) : MachineConditions {
    override fun isHalted(machineId: String): Boolean = absentWorkers.isOccupied(machineId)
}

/** A machine in the group that an update stops now keeps its parts and its progress until it goes on. */
internal class UpdatingMachines(private val updates: MachineUpdates) : MachineConditions {
    override fun isHalted(machineId: String): Boolean = updates.secondsLeft(machineId) != null
}

/**
 * The machines that are not broken. Every system that picks a machine for a job, a visit or a worker
 * asks here or for [workingMachine], so that all of them leave the broken ones alone.
 */
internal val PlacedObjectReads.workingMachines: List<PlacedShopObject.Machine>
    get() = placedMachines.filterNot { it.isBroken }

/** The machine [machineId], or null when it is gone or broken. */
internal fun PlacedObjectReads.workingMachine(machineId: String?): PlacedShopObject.Machine? =
    (machineId?.let(::findObjectById) as? PlacedShopObject.Machine)?.takeUnless { it.isBroken }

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
