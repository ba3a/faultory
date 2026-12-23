package com.faultory.editor.model

import com.faultory.core.factorymap.MapActor
import com.faultory.core.factorymap.MapActorKind
import com.faultory.core.factorymap.MapBelt
import com.faultory.core.factorymap.MapBuilding
import com.faultory.core.factorymap.MapMeeting
import com.faultory.core.factorymap.MapProp
import com.faultory.core.factorymap.MapRoute
import com.faultory.core.factorymap.MapSize
import com.faultory.core.factorymap.Rate
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.editor.ui.tree.AssetSelection
import kotlinx.serialization.KSerializer

/** The six lists of the factory map. */
enum class MapElementKind(val label: String, val pluralLabel: String) {
    BUILDING("building", "Buildings"),
    BELT("belt", "Belts"),
    ACTOR("actor", "Actors"),
    ROUTE("route", "Routes"),
    MEETING("meeting", "Meetings"),
    PROP("prop", "Props");

    val collection: MapCollection<*>
        get() = when (this) {
            BUILDING -> BuildingCollection
            BELT -> BeltCollection
            ACTOR -> ActorCollection
            ROUTE -> RouteCollection
            MEETING -> MeetingCollection
            PROP -> PropCollection
        }
}

/** One list of the factory map, with the [serializer] the inspector edits an entry through. */
abstract class MapCollection<T : Any>(
    val kind: MapElementKind,
    val serializer: KSerializer<T>
) : CatalogCollection<T>(kind.label, kind.pluralLabel) {
    override fun selectionOf(id: String): AssetSelection = AssetSelection.MapElement(kind, id)
}

object BuildingCollection : MapCollection<MapBuilding>(MapElementKind.BUILDING, MapBuilding.serializer()) {
    override fun entries(document: EditorDocument) = document.factoryMap.buildings

    override fun store(document: EditorDocument, entries: List<MapBuilding>) =
        document.copy(factoryMap = document.factoryMap.copy(buildings = entries))

    override fun idOf(entry: MapBuilding) = entry.id

    override fun withId(entry: MapBuilding, id: String) = entry.copy(id = id)

    /** For the first level without a building, in the first free place along the grounds. */
    override fun blank(document: EditorDocument, id: String): MapBuilding {
        val built = document.factoryMap.buildings.map { it.levelId }.toSet()
        val levelIds = document.levelCatalog.levels.map { it.id }
        val grounds = document.factoryMap.grounds
        val first = TileRect(grounds.x + 1, grounds.y + BUILDING_ROW, BUILDING_WIDTH, BUILDING_HEIGHT)
        val area = generateSequence(first) { it.copy(x = it.x + BUILDING_WIDTH + 1) }
            .first { candidate -> document.factoryMap.buildings.none { it.area.overlaps(candidate) } }
        return MapBuilding(
            id = id,
            levelId = levelIds.firstOrNull { it !in built } ?: levelIds.firstOrNull().orEmpty(),
            area = area,
            skin = "building_$id",
        )
    }
}

object BeltCollection : MapCollection<MapBelt>(MapElementKind.BELT, MapBelt.serializer()) {
    override fun entries(document: EditorDocument) = document.factoryMap.belts

    override fun store(document: EditorDocument, entries: List<MapBelt>) =
        document.copy(factoryMap = document.factoryMap.copy(belts = entries))

    override fun idOf(entry: MapBelt) = entry.id

    override fun withId(entry: MapBelt, id: String) = entry.copy(id = id)

    /** For the first supply link without a belt, as a short straight run for the author to place. */
    override fun blank(document: EditorDocument, id: String): MapBelt {
        val map = document.factoryMap
        val built = map.belts.map { it.fromLevelId to it.toLevelId }.toSet()
        val link = document.levelCatalog.supplyLinks().firstOrNull { it !in built }
        val y = map.grounds.y + 1 + map.belts.size
        return MapBelt(
            id = id,
            fromLevelId = link?.first.orEmpty(),
            toLevelId = link?.second.orEmpty(),
            checkpoints = listOf(
                TileCoordinate(map.grounds.x + 1, y),
                TileCoordinate(map.grounds.x + BLANK_PATH_TILES, y),
            ),
        )
    }
}

object ActorCollection : MapCollection<MapActor>(MapElementKind.ACTOR, MapActor.serializer()) {
    override fun entries(document: EditorDocument) = document.factoryMap.actors

    override fun store(document: EditorDocument, entries: List<MapActor>) =
        document.copy(factoryMap = document.factoryMap.copy(actors = entries))

    override fun idOf(entry: MapActor) = entry.id

    override fun withId(entry: MapActor, id: String) = entry.copy(id = id)

    override fun blank(document: EditorDocument, id: String) = MapActor(
        id = id,
        kind = MapActorKind.PERSON,
        skin = "actor_$id",
        speed = 1f,
        size = MapSize(1f, 1f),
        fallbackColor = BLANK_COLOR,
    )
}

object RouteCollection : MapCollection<MapRoute>(MapElementKind.ROUTE, MapRoute.serializer()) {
    override fun entries(document: EditorDocument) = document.factoryMap.routes

    override fun store(document: EditorDocument, entries: List<MapRoute>) =
        document.copy(factoryMap = document.factoryMap.copy(routes = entries))

    override fun idOf(entry: MapRoute) = entry.id

    override fun withId(entry: MapRoute, id: String) = entry.copy(id = id)

    override fun blank(document: EditorDocument, id: String): MapRoute {
        val grounds = document.factoryMap.grounds
        return MapRoute(
            id = id,
            path = listOf(
                TileCoordinate(grounds.x + 1, grounds.y + 1),
                TileCoordinate(grounds.x + BLANK_PATH_TILES, grounds.y + 1),
            ),
            actorIds = listOfNotNull(document.factoryMap.actors.firstOrNull()?.id),
            rate = Rate(base = 1f),
            maxActors = 1,
        )
    }
}

object MeetingCollection : MapCollection<MapMeeting>(MapElementKind.MEETING, MapMeeting.serializer()) {
    override fun entries(document: EditorDocument) = document.factoryMap.meetings

    override fun store(document: EditorDocument, entries: List<MapMeeting>) =
        document.copy(factoryMap = document.factoryMap.copy(meetings = entries))

    override fun idOf(entry: MapMeeting) = entry.id

    override fun withId(entry: MapMeeting, id: String) = entry.copy(id = id)

    /** Without roles: a role is an error until a route stop provides it. */
    override fun blank(document: EditorDocument, id: String) =
        MapMeeting(id = id, roles = emptyList(), seconds = BLANK_MEETING_SECONDS, maxWaitSeconds = BLANK_WAIT_SECONDS)
}

object PropCollection : MapCollection<MapProp>(MapElementKind.PROP, MapProp.serializer()) {
    override fun entries(document: EditorDocument) = document.factoryMap.props

    override fun store(document: EditorDocument, entries: List<MapProp>) =
        document.copy(factoryMap = document.factoryMap.copy(props = entries))

    override fun idOf(entry: MapProp) = entry.id

    override fun withId(entry: MapProp, id: String) = entry.copy(id = id)

    override fun blank(document: EditorDocument, id: String): MapProp {
        val grounds = document.factoryMap.grounds
        return MapProp(
            id = id,
            position = TileCoordinate(grounds.x + 1, grounds.y + 1),
            size = MapSize(1f, 1f),
            skin = "prop_$id",
            fallbackColor = BLANK_COLOR,
        )
    }
}

private const val BUILDING_ROW = 8
private const val BUILDING_WIDTH = 9
private const val BUILDING_HEIGHT = 7
private const val BLANK_PATH_TILES = 4
private const val BLANK_COLOR = "#808080"
private const val BLANK_MEETING_SECONDS = 5f
private const val BLANK_WAIT_SECONDS = 10f
