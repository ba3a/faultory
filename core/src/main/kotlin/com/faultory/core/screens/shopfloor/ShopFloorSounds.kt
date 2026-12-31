package com.faultory.core.screens.shopfloor

import com.faultory.core.audio.CueClock
import com.faultory.core.audio.SoundCatalog
import com.faultory.core.audio.SoundLayer
import com.faultory.core.audio.SoundPlace
import com.faultory.core.audio.SoundPlayer
import com.faultory.core.encounters.ActorEvent
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.MachineEvent
import com.faultory.core.encounters.ProductPlacedOnBeltEvent
import com.faultory.core.encounters.ProductPlacedOnFloorEvent
import com.faultory.core.encounters.ProductSuppliedEvent
import com.faultory.core.encounters.TileWettedEvent
import com.faultory.core.graphics.MachineActionResolver
import com.faultory.core.graphics.WorkerActionResolver
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.TileCoordinate

/**
 * What the shop floor sounds like. Three sources, all authored in [catalog]:
 *
 * - an event sounds once, where it happened;
 * - an action cue sounds when the animation on screen reaches a phase, so a step lands with its foot;
 * - a loop sounds for as long as belts run or machines work.
 */
class ShopFloorSounds(
    private val catalog: SoundCatalog,
    private val player: SoundPlayer,
    private val placeOf: (worldX: Float, worldY: Float) -> SoundPlace,
    private val shopFloor: ShopFloor,
    /** How far the drawn animation of an object has run; see [EntitySpriteLayer.cyclesOf]. */
    private val cyclesOf: (objectId: String) -> Float?
) {
    private val geometry = ShopFloorGeometry(shopFloor)
    private val cuesByAction = catalog.actionCues.associateBy { it.action }
    private val loopsByAction = catalog.actionLoops.associate { it.action to it.loop }
    private val layersBySound = catalog.sounds.associate { it.id to it.layer }
    private val clocks = mutableMapOf<String, CueClock>()
    private val liveIds = mutableSetOf<String>()

    fun heard(event: GameEvent) {
        val sound = catalog.soundOf(event) ?: return
        // Feedback to the player comes from the interface, not from a spot on the floor.
        val place = if (layersBySound[sound] == SoundLayer.INTERFACE) SoundPlace.CENTRE else placeOf(event)
        player.play(sound, place)
    }

    /** Call once a frame after the floor is drawn. While it is not [isRunning], only the room is left. */
    fun update(frame: ShopFloorFrame, deltaSeconds: Float, isRunning: Boolean) {
        catalog.roomLoop?.let(player::hold)
        if (!isRunning) return
        catalog.beltLoop?.let { loop ->
            for (tile in shopFloor.grid.beltTiles) player.hold(loop, placeOf(tile))
        }
        liveIds.clear()
        for (placedObject in frame.placedObjects) {
            liveIds += placedObject.id
            soundAction(frame, placedObject, deltaSeconds)
        }
        clocks.keys.retainAll(liveIds)
    }

    private fun soundAction(frame: ShopFloorFrame, placedObject: PlacedShopObject, deltaSeconds: Float) {
        val action = actionOf(placedObject)
        val cue = cuesByAction[action]
        val clock = clocks.getOrPut(placedObject.id, ::CueClock)
        val isCued = clock.advance(action, cue, cyclesOf(placedObject.id), deltaSeconds)
        val loop = loopsByAction[action]
        if (!isCued && loop == null) return

        val position = frame.renderPositionOf(placedObject)
        val place = placeOf(position.worldX, position.worldY)
        if (isCued && cue != null) player.play(cue.sound, place)
        if (loop != null) player.hold(loop, place)
    }

    private fun actionOf(placedObject: PlacedShopObject): String = when (placedObject) {
        is PlacedShopObject.Machine -> MachineActionResolver.actionFor(shopFloor, placedObject)
        is PlacedShopObject.Worker -> WorkerActionResolver.actionFor(
            placedObject,
            shopFloor.workerAnimationState(placedObject.id),
            shopFloor::interactionDefinitionFor
        )
    }

    /** The middle of the screen for an event that names no place, or a unit that is gone already. */
    private fun placeOf(event: GameEvent): SoundPlace {
        val tile = when (event) {
            is ProductSuppliedEvent -> event.tile
            is ProductPlacedOnBeltEvent -> event.tile
            is ProductPlacedOnFloorEvent -> event.tile
            is TileWettedEvent -> event.tile
            else -> null
        }
        if (tile != null) return placeOf(tile)
        val objectId = (event as? ActorEvent)?.objectId ?: (event as? MachineEvent)?.machineId
        val source = objectId?.let(shopFloor::findObjectById) ?: return SoundPlace.CENTRE
        val position = geometry.renderPositionFor(source)
        return placeOf(position.worldX, position.worldY)
    }

    private fun placeOf(tile: TileCoordinate): SoundPlace =
        placeOf(shopFloor.grid.worldXFor(tile), shopFloor.grid.worldYFor(tile))
}
