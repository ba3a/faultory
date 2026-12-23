package com.faultory.editor.model

import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapActorKind
import com.faultory.core.graphics.InteractionCatalog
import com.faultory.core.graphics.SkinActionCatalog

/** The actions the actors of the map can play, for what is authored on a route or a meeting. */
class MapActions(private val map: FactoryMap, private val interactions: InteractionCatalog) {
    /** Of the kinds of [actorIds]; of both kinds when none of them is known. */
    fun ofActors(actorIds: Collection<String>): List<String> {
        val kinds = map.actors.filter { it.id in actorIds }.map { it.kind }.distinct().sorted()
        return kinds.ifEmpty { MapActorKind.entries }
            .flatMap {
                when (it) {
                    MapActorKind.PERSON -> SkinActionCatalog.workerActions(interactions)
                    MapActorKind.VEHICLE -> SkinActionCatalog.vehicle
                }
            }
            .distinct()
    }

    /** Of the actors of the routes that stop at the meeting with the role. */
    fun ofMeetingRole(meetingId: String, roleId: String): List<String> = ofActors(
        map.routes
            .filter { route -> route.stops.any { it.meetingId == meetingId && it.role == roleId } }
            .flatMap { it.actorIds },
    )
}
