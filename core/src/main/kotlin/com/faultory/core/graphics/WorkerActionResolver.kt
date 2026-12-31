package com.faultory.core.graphics

import com.faultory.core.shop.BeltRidePhase
import com.faultory.core.shop.InteractionRole
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.UnitPhase
import com.faultory.core.shop.WorkerAnimationState

object WorkerActionResolver {
    /**
     * [catalogLookup] resolves the clip names for an in-flight interaction. Passing null - or an
     * interaction the catalog does not know - simply falls through to the ordinary belt and walk
     * states, so a missing presentation asset never stalls a worker. [pastime] is what a worker does
     * while it stands with empty hands.
     */
    fun actionFor(
        placedObject: PlacedShopObject.Worker,
        animation: WorkerAnimationState,
        pastime: SpriteAction = SpriteAction.IDLE,
        catalogLookup: (String) -> InteractionDefinition? = { null }
    ): String {
        // A unit phase outranks everything: it is involuntary and the worker is off its feet, so
        // no other state it was in still describes what it is doing.
        animation.unitPhase?.let { return actionFor(it) }

        // An interaction outranks belt phase and walking: both participants stand still for its
        // duration, so whatever they were doing before is no longer what they are doing.
        animation.interaction
            ?.let { catalogLookup(it.definitionId)?.let { definition -> definition to it.role } }
            ?.let { (definition, role) -> return actionFor(definition, role) }

        return when (animation.beltRidePhase) {
            BeltRidePhase.ENTERING -> SpriteAction.BELT_ENTER.id
            BeltRidePhase.RIDING -> SpriteAction.BELT_RIDE.id
            BeltRidePhase.EXITING -> SpriteAction.BELT_EXIT.id
            // Pursuit is alert locomotion, so it only replaces the walk cycle. A guard standing
            // still mid-chase - replanning its route - is idle, and reads better as such.
            null -> when {
                !isMoving(placedObject) -> standingAction(placedObject, pastime).id
                placedObject.pursuitTargetWorkerId != null -> SpriteAction.PURSUE.id
                placedObject.carriedProductId != null -> SpriteAction.CARRY.id
                else -> SpriteAction.WALK.id
            }
        }
    }

    /** Hands that hold a product hold no glass and pet no cat. */
    private fun standingAction(placedObject: PlacedShopObject.Worker, pastime: SpriteAction): SpriteAction =
        if (placedObject.carriedProductId == null) pastime else SpriteAction.IDLE

    private fun isMoving(placedObject: PlacedShopObject.Worker): Boolean =
        placedObject.movementPath.isNotEmpty() && placedObject.movementProgress < 1f

    fun actionFor(unitPhase: UnitPhase): String = when (unitPhase) {
        UnitPhase.FALLING -> SpriteAction.FALL.id
        UnitPhase.LYING -> SpriteAction.LIE.id
        UnitPhase.STANDING -> SpriteAction.STAND_UP.id
        UnitPhase.DESTROYING_PRODUCT -> SpriteAction.DESTROY.id
    }

    fun actionFor(definition: InteractionDefinition, role: InteractionRole): String = when (role) {
        InteractionRole.INITIATOR -> definition.initiatorAction
        InteractionRole.RECIPIENT -> definition.recipientAction
    }

    fun orientationFor(placedObject: PlacedShopObject.Worker, animation: WorkerAnimationState): Orientation {
        // Interacting workers were turned to face each other when the pairing began, and hold
        // still, so the placed orientation is already the right one.
        if (animation.interaction != null) {
            return placedObject.orientation
        }

        val nextTile = placedObject.movementPath.firstOrNull() ?: return placedObject.orientation
        return Orientation.between(placedObject.position, nextTile) ?: placedObject.orientation
    }
}
