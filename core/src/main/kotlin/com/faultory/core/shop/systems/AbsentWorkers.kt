package com.faultory.core.shop.systems

import com.faultory.core.shop.AbsentWorker
import com.faultory.core.shop.PlacedShopObject

/**
 * Owns the workers who are away from their jobs, on the way out or off the floor already, with the
 * job each of them left. It holds no rules and publishes nothing: [WorkerTaking] adds to it and
 * [AbsentWorkerSystem] sees them out and brings them back.
 */
internal class AbsentWorkers(saved: List<AbsentWorker> = emptyList()) {
    private val rows = saved.associateByTo(LinkedHashMap()) { it.worker.id }

    val all: Collection<AbsentWorker> get() = rows.values

    /** Those who are not on the floor at all. */
    val offFloor: List<PlacedShopObject.Worker> get() = all.filter { !it.isWalkingOut }.map { it.worker }

    /** The machines that wait for their operator to come back. */
    val waitingMachineIds: Set<String> get() = all.mapNotNullTo(HashSet()) { it.worker.assignedMachineId }

    operator fun contains(workerId: String): Boolean = workerId in rows

    /** Adds or replaces the row of this worker. */
    fun put(absent: AbsentWorker) {
        rows[absent.worker.id] = absent
    }

    fun remove(workerId: String) {
        rows.remove(workerId)
    }

    /** Ids can be issued again after a reload, so no one may come back to a machine that is gone. */
    fun forgetMachine(machineId: String) {
        rows.replaceAll { _, absent ->
            if (absent.worker.assignedMachineId != machineId) absent
            else absent.copy(worker = absent.worker.copy(assignedMachineId = null, assignedSlotIndex = null))
        }
    }

    fun snapshot(): List<AbsentWorker> = all.toList()
}
