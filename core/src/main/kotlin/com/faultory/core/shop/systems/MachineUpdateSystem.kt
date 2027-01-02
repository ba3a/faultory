package com.faultory.core.shop.systems

import com.faultory.core.encounters.MachineUpdateEndedEvent
import com.faultory.core.encounters.MachineUpdateStartedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.shop.MachineUpdateState
import com.faultory.core.shop.PlacedShopObject

/**
 * Runs the updates that waves order: it draws the groups from the automatic machines that stand when
 * the wave starts, and stops one group after the other. [UpdatingMachines] halts the group.
 */
internal class MachineUpdateSystem(
    private val access: MachineUpdateAccess,
    private val updates: MachineUpdates,
    private val chance: ChanceOracle,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : SimulationSystem {
    override val phase = SimulationPhase.VISITORS

    override fun step(context: SystemContext) {
        if (!context.isShiftStarted) return
        for (update in updates.running.toList()) advance(update, context.deltaSeconds)
        for (order in updates.takeOrders()) start(order)
    }

    private fun start(order: MachineUpdates.Order) {
        val machineIds = access.placedMachines
            .filter { access.machineSpecsById[it.catalogId]?.isAutomated() == true }
            .map { it.id }
        val groups = inGroups(shuffled(machineIds), order.update.groupCount)
        if (groups.isEmpty()) return
        stopCurrentGroup(
            MachineUpdateState(
                waveId = order.waveId,
                groups = groups,
                secondsPerGroup = order.update.secondsPerGroup,
                remainingSeconds = order.update.secondsPerGroup
            )
        )
    }

    private fun shuffled(machineIds: List<String>): List<String> {
        val left = machineIds.toMutableList()
        return List(left.size) { left.removeAt(chance.pick(ChanceKind.UPDATE_ORDER, left.size)) }
    }

    /** As even as possible: the first groups get the extra machines, and no group is empty. */
    private fun inGroups(machineIds: List<String>, groupCount: Int): List<List<String>> {
        val count = groupCount.coerceAtLeast(1)
        val left = ArrayDeque(machineIds)
        return List(count) { index ->
            val size = machineIds.size / count + if (index < machineIds.size % count) 1 else 0
            List(size) { left.removeFirst() }
        }.filter { it.isNotEmpty() }
    }

    private fun advance(saved: MachineUpdateState, deltaSeconds: Float) {
        val update = saved.copy(remainingSeconds = saved.remainingSeconds - deltaSeconds)
        if (update.remainingSeconds > 0f) {
            updates.put(update)
            return
        }
        for (machine in machinesOf(update)) {
            events.publish {
                MachineUpdateEndedEvent(
                    machineId = machine.id,
                    waveId = update.waveId,
                    tile = machine.position,
                    levelId = it
                )
            }
        }
        if (update.groupIndex >= update.groups.lastIndex) {
            updates.remove(update.waveId)
            return
        }
        // What a long tick overran comes off the next group, so the whole update keeps its length.
        stopCurrentGroup(
            update.copy(
                groupIndex = update.groupIndex + 1,
                remainingSeconds = update.remainingSeconds + update.secondsPerGroup
            )
        )
    }

    private fun stopCurrentGroup(update: MachineUpdateState) {
        updates.put(update)
        for (machine in machinesOf(update)) {
            events.publish {
                MachineUpdateStartedEvent(
                    machineId = machine.id,
                    waveId = update.waveId,
                    tile = machine.position,
                    levelId = it
                )
            }
        }
    }

    private fun machinesOf(update: MachineUpdateState): List<PlacedShopObject.Machine> =
        update.currentGroup.mapNotNull { access.findObjectById(it) as? PlacedShopObject.Machine }
}
