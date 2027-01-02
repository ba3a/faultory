package com.faultory.core.shop.systems

import com.faultory.core.content.WaveContent
import com.faultory.core.shop.MachineUpdateState

/**
 * Owns the updates that run now, one row per wave. It holds no rules and publishes nothing:
 * [WaveSystem] orders an update and [MachineUpdateSystem] runs it in the same tick.
 */
internal class MachineUpdates(saved: List<MachineUpdateState> = emptyList()) {
    private val ordered = mutableListOf<Order>()
    private val rows = saved.associateByTo(LinkedHashMap()) { it.waveId }

    val running: Collection<MachineUpdateState> get() = rows.values

    class Order(val waveId: String, val update: WaveContent.MachineUpdate)

    fun order(waveId: String, update: WaveContent.MachineUpdate) {
        ordered += Order(waveId, update)
    }

    fun takeOrders(): List<Order> = ordered.toList().also { ordered.clear() }

    /** Adds or replaces the row of this update. */
    fun put(update: MachineUpdateState) {
        rows[update.waveId] = update
    }

    fun remove(waveId: String) {
        rows.remove(waveId)
    }

    /** Until [machineId] works again, or null when no update stops it now. */
    fun secondsLeft(machineId: String): Float? =
        running.filter { machineId in it.currentGroup }.maxOfOrNull { it.remainingSeconds }

    /** Ids can be issued again after a reload, so no group may keep a machine that is gone. */
    fun forgetMachine(machineId: String) {
        rows.replaceAll { _, update -> update.copy(groups = update.groups.map { it - machineId }) }
    }

    fun snapshot(): List<MachineUpdateState> = running.toList()
}
