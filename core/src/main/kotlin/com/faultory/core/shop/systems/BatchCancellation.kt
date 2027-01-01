package com.faultory.core.shop.systems

import com.faultory.core.encounters.ProductionCancelledEvent
import com.faultory.core.encounters.ShopFloorEvents

/** Loses the unfinished batch of [machineId], if it has one. A finished batch stays. */
internal fun ProductionStateWrites.cancelBatch(machineId: String, events: ShopFloorEvents) {
    val batch = machineProductionStateFor(machineId)?.takeUnless { it.isComplete } ?: return
    mutableMachineProductionStates.removeAll { it.machineId == machineId }
    events.publish {
        ProductionCancelledEvent(
            machineId = machineId,
            productInstanceId = batch.productInstanceId,
            productId = batch.productId,
            levelId = it
        )
    }
}
