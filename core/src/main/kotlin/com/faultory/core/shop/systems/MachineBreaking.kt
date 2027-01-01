package com.faultory.core.shop.systems

import com.faultory.core.encounters.MachineBrokenEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.shop.PlacedShopObject

/**
 * Breaks a machine. Only its unfinished batch is lost; everything else in it goes to free tiles. Its
 * operator keeps the job and waits for the repair, which [PlacementSystem.repair] starts.
 */
internal class MachineBreaking(
    private val access: MachineBreakingAccess,
    private val events: ShopFloorEvents = ShopFloorEvents()
) {
    private val emptying = UnitEmptying(access, events)

    /** [breakerId] breaks [machine]. Nothing happens to one that is broken already. */
    fun breakDown(machine: PlacedShopObject.Machine, breakerId: String) {
        if (machine.isBroken) return
        access.cancelBatch(machine.id, events)
        val inspectedId = access.qaInspectionStates.firstOrNull { it.inspectorObjectId == machine.id }?.productId
        emptying.empty(machine)
        // A verdict that came to nothing does not count: the machine may inspect the product again.
        inspectedId?.let { id -> access.updateProduct(id) { it.inspectedByObjectIds -= machine.id } }
        access.updateMachine(machine.id) {
            it.isBroken = true
            it.faultyInventoryCount = 0
        }
        events.publish {
            MachineBrokenEvent(
                machineId = machine.id,
                catalogId = machine.catalogId,
                breakerObjectId = breakerId,
                tile = machine.position,
                levelId = it
            )
        }
    }
}
