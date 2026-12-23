package com.faultory.core.factorymap

import com.faultory.core.encounters.EventBus
import com.faultory.core.encounters.MapActorEnteredEvent
import com.faultory.core.encounters.MapActorLeftEvent
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.scenery.PositionHash
import com.faultory.core.shop.Orientation
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * The actors of one route: when they appear, where they walk and stop, and when they leave.
 *
 * Every choice hashes the map's seed, the route, the actor's number and the visit number.
 */
internal class RouteTraffic(
    val route: MapRoute,
    private val seed: Long,
    private val visitNumber: Long,
    private val actorsById: Map<String, MapActor>,
    private val meetingsById: Map<String, MapMeeting>,
    private val events: EventBus
) {
    /** In the order they entered. */
    val actors = ArrayList<MapActorState>()

    private val salt = route.id.hashCode()
    private val lastIndex = route.path.lastIndex
    private val loopFrom = route.loopFromIndex?.takeIf { it in 0 until lastIndex }
    private val stopsAt = route.path.indices.map { index -> route.stops.filter { it.pathIndex == index } }
    private val lapLength = loopFrom?.let { from ->
        var length = 0f
        for (index in from..lastIndex) {
            val start = route.path[index]
            val end = route.path[if (index < lastIndex) index + 1 else from]
            length += hypot((end.x - start.x).toFloat(), (end.y - start.y).toFloat())
        }
        length
    } ?: 0f

    private var isWanted = false
    private var actorsPerMinute = 0f
    private var choices: List<MapActor> = emptyList()

    /** The share of the next actor already due; one enters as it reaches [threshold]. */
    private var owed = 0f
    private var nextNumber = 0L
    private var threshold = hashed(0L, Draw.GAP)

    /** A route with no actor to come sends its looping actors home. */
    fun configure(isVisible: Boolean, perMinute: Float, actorIds: List<String>) {
        actorsPerMinute = perMinute
        choices = actorIds.mapNotNull(actorsById::get)
        isWanted = isVisible && perMinute > 0f && choices.isNotEmpty() && route.path.size > 1
        if (!isWanted) owed = 0f
    }

    fun spawn(deltaSeconds: Float) {
        if (!isWanted) return
        owed += deltaSeconds * actorsPerMinute / SECONDS_PER_MINUTE
        if (owed < threshold) return
        val number = nextNumber
        val choice = (PositionHash.of(seed, salt, hashX(number, Draw.ACTOR), visitNumber.toInt()) ushr 1)
        val actor = choices[(choice % choices.size).toInt()]
        val enteredAt = entranceFor(actor)
        if (actors.size >= route.maxActors || enteredAt == null) {
            owed = threshold
            return
        }
        owed -= threshold
        nextNumber++
        // Gaps vary by half either way and average one, which keeps the rate.
        threshold = HALF + hashed(nextNumber, Draw.GAP)
        enter(actor, number, enteredAt)
    }

    fun move(deltaSeconds: Float) {
        // On a loop the first vehicle follows the last one, a lap ahead.
        val tail = if (loopFrom != null) newestVehicle() else null
        var leader: MapActorState? = null
        var index = 0
        while (index < actors.size) {
            val state = actors[index]
            when (state.phase) {
                ActorPhase.WALKING -> walk(state, deltaSeconds, leader, tail)
                ActorPhase.PAUSED -> {
                    state.timer -= deltaSeconds
                    if (state.timer <= 0f) endStop(state)
                }

                ActorPhase.WAITING -> {
                    state.timer += deltaSeconds
                    if (state.timer >= state.maxWaitSeconds) proceed(state)
                }

                ActorPhase.MEETING, ActorPhase.LEFT -> Unit
            }
            if (state.phase == ActorPhase.LEFT) {
                actors.removeAt(index)
                events.publish(MapActorLeftEvent(state.actor.id))
            } else {
                if (isQueued(state)) leader = state
                index++
            }
        }
    }

    /** Goes on after a stop or a meeting. */
    fun proceed(state: MapActorState) {
        state.stopNumber++
        nextStop(state)
    }

    private fun enter(actor: MapActor, number: Long, enteredAt: Float) {
        val state = MapActorState(actor, this, number)
        state.enteredAt = enteredAt
        state.travelled = enteredAt
        // Vehicles share one lap, or they could not keep their gap on it.
        if (loopFrom != null && actor.kind != MapActorKind.VEHICLE) {
            state.shiftX = (hashed(number, Draw.SHIFT_X) - HALF) * 2f * LAP_SHIFT
            state.shiftY = (hashed(number, Draw.SHIFT_Y) - HALF) * 2f * LAP_SHIFT
        }
        state.x = pointX(state, 0)
        state.y = pointY(state, 0)
        actors.add(state)
        events.publish(MapActorEnteredEvent(actor.id))
        arrive(state)
    }

    /**
     * What a newcomer's [MapActorState.travelled] starts at, or null while it must wait outside the
     * map: a vehicle needs the one ahead to have cleared the entrance, and on a loop room for all to
     * move on.
     */
    private fun entranceFor(actor: MapActor): Float? {
        if (actor.kind != MapActorKind.VEHICLE) return 0f
        val newest = newestVehicle() ?: return 0f
        val gap = gapBetween(newest.actor, actor)
        if (newest.travelled - newest.enteredAt < gap) return null
        if (loopFrom == null) return 0f
        var oldest: MapActorState = newest
        var taken = actor.size.width + VEHICLE_GAP
        for (index in actors.indices.reversed()) {
            val state = actors[index]
            if (!isQueued(state)) continue
            oldest = state
            taken += state.actor.size.width + VEHICLE_GAP
        }
        val start = floor((newest.travelled - gap) / lapLength) * lapLength
        val isBlocking = oldest.travelled + gapBetween(actor, oldest.actor) > start + lapLength
        return start.takeUnless { isBlocking || taken > lapLength - VEHICLE_GAP }
    }

    private fun newestVehicle(): MapActorState? {
        for (index in actors.indices.reversed()) {
            if (isQueued(actors[index])) return actors[index]
        }
        return null
    }

    /** A vehicle that others on the route keep their gap to. */
    private fun isQueued(state: MapActorState): Boolean =
        state.actor.kind == MapActorKind.VEHICLE && !state.isReturning

    private fun gapBetween(ahead: MapActor, behind: MapActor): Float =
        (ahead.size.width + behind.size.width) / 2f + VEHICLE_GAP

    private fun walk(state: MapActorState, deltaSeconds: Float, leader: MapActorState?, tail: MapActorState?) {
        var budget = state.actor.speed * deltaSeconds
        val ahead = leader ?: tail?.takeIf { it !== state }
        if (ahead != null && isQueued(state)) {
            val laps = if (leader == null) lapLength else 0f
            val room = ahead.travelled + laps - gapBetween(ahead.actor, state.actor) - state.travelled
            budget = minOf(budget, room).coerceAtLeast(0f)
        }
        // Bounded, so a lap of no length cannot hang the frame.
        var arrivals = 0
        while (state.phase == ActorPhase.WALKING && budget > 0f && arrivals <= lastIndex) {
            val dx = pointX(state, state.target) - state.x
            val dy = pointY(state, state.target) - state.y
            val distance = sqrt(dx * dx + dy * dy)
            if (distance > 0f) state.heading = headingOf(dx, dy)
            if (distance <= budget) {
                state.x += dx
                state.y += dy
                state.travelled += distance
                budget -= distance
                arrivals++
                arrive(state)
            } else {
                state.x += dx / distance * budget
                state.y += dy / distance * budget
                state.travelled += budget
                budget = 0f
            }
        }
    }

    private fun arrive(state: MapActorState) {
        state.at = state.target
        // A lap ends where it began; there an actor no longer wanted turns back.
        if (state.at == loopFrom && !isWanted) state.isReturning = true
        if (state.isReturning) {
            if (state.at == 0) {
                state.phase = ActorPhase.LEFT
            } else {
                walkTo(state, state.at - 1)
            }
            return
        }
        state.stopNumber = 0
        nextStop(state)
    }

    private fun nextStop(state: MapActorState) {
        val stop = stopsAt[state.at].getOrNull(state.stopNumber)
        if (stop == null) {
            val next = if (state.at < lastIndex) state.at + 1 else loopFrom
            if (next == null) state.phase = ActorPhase.LEFT else walkTo(state, next)
            return
        }
        state.stop = stop
        state.phase = ActorPhase.PAUSED
        state.action = stop.action
        state.timer = stop.seconds
        if (stop.seconds <= 0f) endStop(state)
    }

    private fun endStop(state: MapActorState) {
        val stop = state.stop
        val meeting = stop?.meetingId?.let(meetingsById::get)?.takeIf { meeting ->
            meeting.roles.any { it.id == stop.role }
        }
        if (meeting == null) {
            proceed(state)
            return
        }
        state.phase = ActorPhase.WAITING
        state.action = SpriteAction.IDLE.id
        state.timer = 0f
        state.maxWaitSeconds = meeting.maxWaitSeconds
    }

    private fun walkTo(state: MapActorState, target: Int) {
        state.target = target
        state.phase = ActorPhase.WALKING
        state.action = if (state.actor.kind == MapActorKind.VEHICLE) SpriteAction.DRIVE.id else SpriteAction.WALK.id
    }

    private fun pointX(state: MapActorState, index: Int): Float =
        route.path[index].x + HALF + if (isOnLap(index)) state.shiftX else 0f

    private fun pointY(state: MapActorState, index: Int): Float =
        route.path[index].y + HALF + if (isOnLap(index)) state.shiftY else 0f

    private fun isOnLap(index: Int): Boolean = loopFrom != null && index >= loopFrom

    private fun headingOf(dx: Float, dy: Float): Orientation = when {
        abs(dx) >= abs(dy) -> if (dx > 0f) Orientation.EAST else Orientation.WEST
        dy > 0f -> Orientation.NORTH
        else -> Orientation.SOUTH
    }

    /** A value in `[0, 1)` for one draw of one actor. */
    private fun hashed(number: Long, draw: Draw): Float =
        PositionHash.unitFloat(seed, salt, hashX(number, draw), visitNumber.toInt())

    private fun hashX(number: Long, draw: Draw): Int = number.toInt() * Draw.entries.size + draw.ordinal

    private enum class Draw { GAP, ACTOR, SHIFT_X, SHIFT_Y }

    private companion object {
        const val SECONDS_PER_MINUTE = 60f
        const val HALF = 0.5f
        const val VEHICLE_GAP = 0.5f

        /** The most a lap is moved along each axis, in tiles. */
        const val LAP_SHIFT = 0.75f
    }
}
