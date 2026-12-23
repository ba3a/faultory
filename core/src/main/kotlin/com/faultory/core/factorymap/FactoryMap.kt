package com.faultory.core.factorymap

import com.faultory.core.encounters.Condition
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.shop.CameraFraming
import com.faultory.core.shop.ScenerySpec
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import kotlinx.serialization.Serializable

/**
 * The whole factory as one authored map: levels are [buildings], supply links are [belts], and
 * actors and props are scenery around them. Nothing here changes a level. All coordinates are world
 * tiles, as in a shop blueprint.
 */
@Serializable
data class FactoryMap(
    /** The walled area. [scenery] treats it as a shop treats its floor. */
    val grounds: TileRect,
    val camera: CameraFraming,
    val scenery: ScenerySpec = ScenerySpec(),
    /** Base of every hashed choice on the map: spawn times, actor choice and cargo order. */
    val seed: Long = 0L,
    val buildings: List<MapBuilding> = emptyList(),
    val belts: List<MapBelt> = emptyList(),
    val actors: List<MapActor> = emptyList(),
    val routes: List<MapRoute> = emptyList(),
    val meetings: List<MapMeeting> = emptyList(),
    val props: List<MapProp> = emptyList(),
    /** How fast cargo rides the map's belts. */
    val beltTilesPerSecond: Float = 1.5f,
    val returnScene: ReturnSceneTiming = ReturnSceneTiming()
)

/** How long each step of the scene that plays on a return to the map takes. */
@Serializable
data class ReturnSceneTiming(
    /** One camera move to a building. */
    val moveSeconds: Float = 0.8f,
    /** From one new star to the next. */
    val starSeconds: Float = 0.35f,
    /** The new belts run this long before the camera leaves. */
    val beltSeconds: Float = 0.6f,
    val unlockSeconds: Float = 1f,
    /** Lets the last change be seen when no building unlocks. */
    val holdSeconds: Float = 0.6f
)

/** A width and height in tiles; unlike a [TileRect] it may be a fraction of a tile. */
@Serializable
data class MapSize(
    val width: Float,
    val height: Float
)

@Serializable
data class MapBuilding(
    val id: String,
    val levelId: String,
    val area: TileRect,
    val skin: String,
    val stages: List<Stage> = emptyList()
)

/** The belt of one supply link, drawn through [checkpoints] from the supplier to the consumer. */
@Serializable
data class MapBelt(
    val id: String,
    val fromLevelId: String,
    val toLevelId: String,
    val checkpoints: List<TileCoordinate>,
    val skin: String? = null
)

@Serializable
enum class MapActorKind { PERSON, VEHICLE }

@Serializable
data class MapActor(
    val id: String,
    val kind: MapActorKind,
    val skin: String,
    /** Tiles per second. */
    val speed: Float,
    val size: MapSize,
    /** `#RRGGBB` or `#RRGGBBAA`, drawn while [skin] has no art. */
    val fallbackColor: String
)

/** A path that actors of [actorIds] travel, appearing at its start and leaving at its end. */
@Serializable
data class MapRoute(
    val id: String,
    val path: List<TileCoordinate>,
    val actorIds: List<String>,
    val rate: Rate,
    val maxActors: Int,
    val stops: List<RouteStop> = emptyList(),
    val stages: List<Stage> = emptyList(),
    /** When set, the route repeats from this path point instead of ending. */
    val loopFromIndex: Int? = null,
    /** The text a click on one of its actors shows. */
    val textId: String? = null
)

/** A pause at `path[pathIndex]`; with [meetingId] the actor also waits there for that meeting. */
@Serializable
data class RouteStop(
    val pathIndex: Int,
    val seconds: Float = 0f,
    val action: String = SpriteAction.IDLE.id,
    val meetingId: String? = null,
    val role: String? = null
)

/** Joins actors of different routes: it starts when every one of [roles] is present. */
@Serializable
data class MapMeeting(
    val id: String,
    val roles: List<MeetingRole>,
    val seconds: Float,
    /** An actor that waits longer continues its route. */
    val maxWaitSeconds: Float
)

@Serializable
data class MeetingRole(
    val id: String,
    val action: String
)

@Serializable
data class MapProp(
    val id: String,
    val position: TileCoordinate,
    val size: MapSize,
    val skin: String,
    /** `#RRGGBB` or `#RRGGBBAA`, drawn while [skin] has no art. */
    val fallbackColor: String,
    val textId: String? = null,
    val stages: List<Stage> = emptyList()
)

/**
 * What changes on an element while [condition] holds. Stages are ordered and the last one that
 * holds wins; a null field keeps the element's own value.
 */
@Serializable
data class Stage(
    val condition: Condition,
    val visible: Boolean? = null,
    val action: String? = null,
    val rate: Rate? = null,
    val actorIds: List<String>? = null
)

/** A number about the factory as it runs now. */
@Serializable
enum class FactoryMetric { GOOD_PRODUCTS, WORKERS, AUTOMATIC_PRODUCERS, AUTOMATION_PERCENT }

/** Actors per minute: `base + perUnit * metric`, limited by [max]. */
@Serializable
data class Rate(
    val base: Float,
    val perUnit: Float = 0f,
    val metric: FactoryMetric? = null,
    val max: Float? = null
)
