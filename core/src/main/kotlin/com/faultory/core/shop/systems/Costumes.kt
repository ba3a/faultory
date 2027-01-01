package com.faultory.core.shop.systems

import com.faultory.core.content.CostumeDefinition
import com.faultory.core.shop.PlacedShopObject

/** What a costume does to the work of whoever wears it. [PlacementSystem] puts it on and takes it off. */
internal class Costumes(
    private val costumesById: Map<String, CostumeDefinition>,
    private val objects: PlacedObjectReads
) : WorkerConditions {
    override fun conditionOf(workerId: String): WorkerCondition {
        val costumeId = (objects.findObjectById(workerId) as? PlacedShopObject.Worker)?.costumeId
            ?: return WorkerCondition.NONE
        // A costume that is no longer authored slows nobody down.
        return costumesById[costumeId]?.let { WorkerCondition(speedFactor = it.speedFactor) } ?: WorkerCondition.NONE
    }
}
