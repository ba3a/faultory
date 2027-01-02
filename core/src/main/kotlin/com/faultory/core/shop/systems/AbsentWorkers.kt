package com.faultory.core.shop.systems

import com.faultory.core.shop.AbsentWorker
import com.faultory.core.shop.MachinePass
import com.faultory.core.shop.PlacedShopObject

/**
 * Owns everyone who is off the floor. Some are away from their jobs, on the way out or gone already,
 * with the job each of them left: [WorkerTaking] adds those and [AbsentWorkerSystem] sees them out and
 * brings them back. The others go through a machine: [BeltEndSystem] lets them in and out. This class
 * holds no rules and publishes nothing.
 */
internal class AbsentWorkers(
    saved: List<AbsentWorker> = emptyList(),
    savedPasses: List<MachinePass> = emptyList()
) {
    private val rows = saved.associateByTo(LinkedHashMap()) { it.worker.id }
    private val passRows = savedPasses.associateByTo(LinkedHashMap()) { it.worker.id }

    val all: Collection<AbsentWorker> get() = rows.values

    /** Those who are not on the floor at all. */
    val offFloor: List<PlacedShopObject.Worker>
        get() = all.filter { !it.isWalkingOut }.map { it.worker } + passes.map { it.worker }

    /** Those who go through a machine. */
    val passes: Collection<MachinePass> get() = passRows.values

    /** Whether somebody is in the machine [machineId]. */
    fun isOccupied(machineId: String): Boolean = passRows.values.any { it.machineId == machineId }

    fun isInMachine(workerId: String): Boolean = workerId in passRows

    /** The machines that wait for their operator to come back. */
    val waitingMachineIds: Set<String> get() = all.mapNotNullTo(HashSet()) { it.worker.assignedMachineId }

    operator fun contains(workerId: String): Boolean = workerId in rows

    /** Adds or replaces the row of this worker. */
    fun put(absent: AbsentWorker) {
        rows[absent.worker.id] = absent
    }

    /** Adds or replaces the pass of this person. */
    fun put(pass: MachinePass) {
        passRows[pass.worker.id] = pass
    }

    fun remove(workerId: String) {
        rows.remove(workerId)
    }

    fun removePass(workerId: String) {
        passRows.remove(workerId)
    }

    /** Ids can be issued again after a reload, so no one may come back to a machine that is gone. */
    fun forgetMachine(machineId: String) {
        rows.replaceAll { _, absent ->
            if (absent.worker.assignedMachineId != machineId) absent
            else absent.copy(worker = absent.worker.copy(assignedMachineId = null, assignedSlotIndex = null))
        }
    }

    fun snapshot(): List<AbsentWorker> = all.toList()

    fun passSnapshot(): List<MachinePass> = passes.toList()
}
