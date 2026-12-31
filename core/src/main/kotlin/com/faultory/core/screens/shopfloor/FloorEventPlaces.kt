package com.faultory.core.screens.shopfloor

import com.faultory.core.encounters.ActorEvent
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.MachineEvent
import com.faultory.core.encounters.TileEvent
import com.faultory.core.shop.ShopFloor

/** The unit an event is about, or null when it is about none. */
val GameEvent.unitId: String?
    get() = (this as? ActorEvent)?.objectId ?: (this as? MachineEvent)?.machineId

/** Where on the floor an event happens, for all that is heard and seen of it. */
class FloorEventPlaces(private val shopFloor: ShopFloor, private val geometry: ShopFloorGeometry) {
    /** The tile-sized box of the place, or null for an event that names no place on this floor. */
    fun placeOf(event: GameEvent): RenderPosition? {
        val unit = event.unitId?.let(shopFloor::findObjectById)
        if (unit != null) return geometry.holderAnchorFor(unit)
        val tile = (event as? TileEvent)?.tile ?: return null
        return RenderPosition(shopFloor.grid.worldXFor(tile), shopFloor.grid.worldYFor(tile))
    }
}
