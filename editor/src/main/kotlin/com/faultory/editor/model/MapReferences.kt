package com.faultory.editor.model

import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapRoute
import com.faultory.core.factorymap.RouteStop
import com.faultory.core.factorymap.Stage
import com.faultory.editor.ui.tree.AssetSelection

/** A stage of a map element, with where it is authored. */
data class MapStage(val owner: AssetSelection, val field: String, val stage: Stage)

fun FactoryMap.stages(): List<MapStage> {
    fun of(kind: MapElementKind, id: String, stages: List<Stage>) = stages.mapIndexed { index, stage ->
        MapStage(AssetSelection.MapElement(kind, id), "stages[$index]", stage)
    }
    return buildings.flatMap { of(MapElementKind.BUILDING, it.id, it.stages) } +
        routes.flatMap { of(MapElementKind.ROUTE, it.id, it.stages) } +
        props.flatMap { of(MapElementKind.PROP, it.id, it.stages) }
}

/**
 * Everything on the map that names a level, an actor or a meeting, and how a rename or delete of one
 * cascades. Stage conditions are covered by [rewriteConditions].
 */
class MapReferences(private val map: FactoryMap) {

    fun toLevel(levelId: String): List<Reference> =
        map.buildings.filter { it.levelId == levelId }.map {
            reference(MapElementKind.BUILDING, it.id, "levelId", "Building '${it.id}' shows this level")
        } + map.belts.flatMap { belt ->
            listOf("fromLevelId" to belt.fromLevelId, "toLevelId" to belt.toLevelId)
                .filter { it.second == levelId }
                .map { reference(MapElementKind.BELT, belt.id, it.first, "Belt '${belt.id}' links this level") }
        }

    fun toActor(actorId: String): List<Reference> = map.routes.flatMap { route ->
        val fields = buildList {
            if (actorId in route.actorIds) add("actorIds")
            route.stages.forEachIndexed { index, stage ->
                if (actorId in stage.actorIds.orEmpty()) add("stages[$index].actorIds")
            }
        }
        fields.map { reference(MapElementKind.ROUTE, route.id, it, "Route '${route.id}' sends this actor") }
    }

    fun toMeeting(meetingId: String): List<Reference> = map.routes.flatMap { route ->
        route.stops.indices.filter { route.stops[it].meetingId == meetingId }.map {
            reference(MapElementKind.ROUTE, route.id, "stops[$it].meetingId", "Route '${route.id}' stops for it")
        }
    }

    fun renameLevel(oldId: String, newId: String): FactoryMap {
        val swap = { value: String -> if (value == oldId) newId else value }
        return map.copy(
            buildings = map.buildings.map { it.copy(levelId = swap(it.levelId)) },
            belts = map.belts.map { it.copy(fromLevelId = swap(it.fromLevelId), toLevelId = swap(it.toLevelId)) },
        )
    }

    /** The level's building and the belts of its supply links go with it. */
    fun deleteLevel(levelId: String): FactoryMap = map.copy(
        buildings = map.buildings.filterNot { it.levelId == levelId },
        belts = map.belts.filterNot { it.fromLevelId == levelId || it.toLevelId == levelId },
    )

    fun renameActor(oldId: String, newId: String): FactoryMap =
        rewriteActorIds { ids -> ids.map { if (it == oldId) newId else it } }

    fun deleteActor(actorId: String): FactoryMap = rewriteActorIds { ids -> ids.filterNot { it == actorId } }

    fun renameMeeting(oldId: String, newId: String): FactoryMap =
        rewriteStops { if (it.meetingId == oldId) it.copy(meetingId = newId) else it }

    fun deleteMeeting(meetingId: String): FactoryMap =
        rewriteStops { if (it.meetingId == meetingId) it.copy(meetingId = null, role = null) else it }

    private fun rewriteActorIds(rewrite: (List<String>) -> List<String>): FactoryMap = rewriteRoutes { route ->
        route.copy(
            actorIds = rewrite(route.actorIds),
            stages = route.stages.map { it.copy(actorIds = it.actorIds?.let(rewrite)) },
        )
    }

    private fun rewriteStops(rewrite: (RouteStop) -> RouteStop): FactoryMap =
        rewriteRoutes { it.copy(stops = it.stops.map(rewrite)) }

    private fun rewriteRoutes(rewrite: (MapRoute) -> MapRoute): FactoryMap = map.copy(routes = map.routes.map(rewrite))

    private fun reference(kind: MapElementKind, id: String, field: String, description: String) =
        Reference(AssetSelection.MapElement(kind, id), field, description)
}
