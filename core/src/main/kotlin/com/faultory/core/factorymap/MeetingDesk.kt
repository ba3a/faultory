package com.faultory.core.factorymap

import com.faultory.core.encounters.EventBus
import com.faultory.core.encounters.MapMeetingEndedEvent
import com.faultory.core.encounters.MapMeetingStartedEvent

/**
 * Starts a meeting once an actor waits in each of its roles, and sends them on when it is over. One
 * meeting of a kind runs at a time.
 */
internal class MeetingDesk(
    meetings: List<MapMeeting>,
    private val routes: List<RouteTraffic>,
    private val events: EventBus
) {
    private class Table(val meeting: MapMeeting) {
        val seated = ArrayList<MapActorState>()
        var remaining = 0f
        var isRunning = false
    }

    private val tables = meetings.filter { it.roles.isNotEmpty() }.map(::Table)

    fun finish(deltaSeconds: Float) {
        for (index in tables.indices) {
            val table = tables[index]
            if (!table.isRunning) continue
            table.remaining -= deltaSeconds
            if (table.remaining > 0f) continue
            table.isRunning = false
            events.publish(MapMeetingEndedEvent(table.meeting.id))
            for (seat in table.seated.indices) {
                val state = table.seated[seat]
                state.route.proceed(state)
            }
            table.seated.clear()
        }
    }

    fun start() {
        for (index in tables.indices) {
            val table = tables[index]
            if (!table.isRunning) seat(table)
        }
    }

    private fun seat(table: Table) {
        val roles = table.meeting.roles
        table.seated.clear()
        for (index in roles.indices) {
            table.seated.add(waitingFor(table, roles[index].id) ?: return)
        }
        for (index in roles.indices) {
            val state = table.seated[index]
            state.phase = ActorPhase.MEETING
            state.action = roles[index].action
        }
        table.remaining = table.meeting.seconds
        table.isRunning = true
        events.publish(MapMeetingStartedEvent(table.meeting.id))
    }

    private fun waitingFor(table: Table, roleId: String): MapActorState? {
        for (routeIndex in routes.indices) {
            val actors = routes[routeIndex].actors
            for (index in actors.indices) {
                val state = actors[index]
                val stop = state.stop
                val isFree = state.isWaiting && stop?.meetingId == table.meeting.id && stop.role == roleId
                if (isFree && state !in table.seated) return state
            }
        }
        return null
    }
}
