package com.faultory.core.shop.systems

import com.faultory.core.encounters.MachineRepairedEvent
import com.faultory.core.encounters.ShopFloorEvents

/** Finishes the repairs that [PlacementSystem.repair] starts. */
internal class MachineRepairSystem(
    private val access: MachineRepairAccess,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : SimulationSystem {
    override val phase = SimulationPhase.PRODUCTION

    override fun step(context: SystemContext) {
        for (machine in access.placedMachines.filter { it.repairSeconds != null }) {
            val left = (machine.repairSeconds ?: continue) - context.deltaSeconds
            if (left > 0f) {
                access.updateMachine(machine.id) { it.repairSeconds = left }
                continue
            }
            access.updateMachine(machine.id) {
                it.isBroken = false
                it.repairSeconds = null
            }
            events.publish { MachineRepairedEvent(machineId = machine.id, tile = machine.position, levelId = it) }
        }
    }
}
