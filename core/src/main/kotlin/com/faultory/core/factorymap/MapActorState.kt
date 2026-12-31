package com.faultory.core.factorymap

import com.faultory.core.graphics.SpriteAction
import com.faultory.core.scenery.SceneryColor
import com.faultory.core.shop.Orientation

internal enum class ActorPhase { WALKING, PAUSED, WAITING, MEETING, LEFT }

/**
 * One actor on a route. The record is live: [FactoryMapScene.update] writes to it until the actor
 * leaves.
 */
class MapActorState internal constructor(
    val actor: MapActor,
    internal val route: RouteTraffic,
    /** Counts the actors of the route since the map opened. */
    val number: Long
) : MapMover {
    override var x: Float = 0f
        internal set
    override var y: Float = 0f
        internal set
    var heading: Orientation = Orientation.SOUTH
        internal set

    /** A [SpriteAction] id, or the one a stop or meeting authors. */
    var action: String = SpriteAction.IDLE.id
        internal set

    val textId: String? get() = route.route.textId
    val animationId = "map:actor:${route.route.id}:$number"

    /** The fallback colour, parsed once; null when it is not a colour. */
    val colorRgba: Int? = SceneryColor.parseOrNull(actor.fallbackColor)

    /** Waiting for a meeting to start. */
    val isWaiting: Boolean get() = phase == ActorPhase.WAITING

    /** Walking back along the route to leave it. */
    var isReturning: Boolean = false
        internal set

    internal var phase = ActorPhase.WALKING

    /** The path point reached last, and the one walked towards. */
    internal var at = 0
    internal var target = 0
    internal var stopNumber = 0
    internal var stop: RouteStop? = null

    /** Seconds left of a stop, or spent waiting. */
    internal var timer = 0f
    internal var maxWaitSeconds = 0f

    /** Tiles walked, which orders the vehicles of a route. It starts at [enteredAt]. */
    var travelled = 0f
        internal set

    /** Tiles a second now. It rises and falls by [acceleration], so nobody starts or stops at once. */
    internal var speed = 0f

    internal val acceleration: Float = actor.speed / when (actor.kind) {
        MapActorKind.PERSON -> PERSON_EASE_SECONDS
        MapActorKind.VEHICLE -> VEHICLE_EASE_SECONDS
    }

    /** Whole laps, for a vehicle that joins a loop behind others. */
    internal var enteredAt = 0f

    /** How far this actor's lap lies from the authored one. */
    internal var shiftX = 0f
    internal var shiftY = 0f

    private companion object {
        /** From standing to full speed, and back. */
        const val PERSON_EASE_SECONDS = 0.5f
        const val VEHICLE_EASE_SECONDS = 1f
    }
}
