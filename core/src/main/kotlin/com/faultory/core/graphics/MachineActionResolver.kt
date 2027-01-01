package com.faultory.core.graphics

import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloor

object MachineActionResolver {
    fun actionFor(shopFloor: ShopFloor, placedObject: PlacedShopObject.Machine): String {
        if (placedObject.isBroken) {
            return SpriteAction.BROKEN.id
        }

        // It keeps its batch or its inspection, but nothing moves.
        if (shopFloor.isHalted(placedObject.id)) {
            return SpriteAction.IDLE.id
        }

        if (shopFloor.machineProductionStateFor(placedObject.id) != null) {
            return SpriteAction.WORKING.id
        }

        // A QA machine holds the product it is checking, which is a working state of its own: the
        // product already plays `inspected`, and the gate scanning it should not read as idle.
        if (shopFloor.isInspecting(placedObject.id)) {
            return SpriteAction.INSPECT.id
        }

        // A full output queue is why the machine stopped, and the one stall worth showing: waiting
        // on inputs is ordinary idling, but a backed-up machine needs the player to act.
        val outputQueue = shopFloor.machineRecipeStateFor(placedObject.id)?.outputQueue.orEmpty()
        if (outputQueue.size >= shopFloor.blueprint.floorTuning.machineOutputQueueCap) {
            return SpriteAction.BLOCKED.id
        }

        return SpriteAction.IDLE.id
    }
}
