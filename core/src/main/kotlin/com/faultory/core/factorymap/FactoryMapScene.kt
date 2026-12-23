package com.faultory.core.factorymap

import com.faultory.core.content.LevelDefinition
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.encounters.EventBus
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.MapElementClickedEvent
import com.faultory.core.encounters.MapOpenedEvent
import com.faultory.core.encounters.MapStageChangedEvent

/**
 * What moves and changes on the factory map, as a function of the saves, the conditions, the visit
 * number and the time since it was opened. It reads saves and never writes them; what happens here
 * is published on [events].
 *
 * Stages are read when the scene is built and again after an event, at most once a second.
 */
class FactoryMapScene(
    map: FactoryMap,
    levels: List<LevelDefinition>,
    /** A fresh context per read, so it sees the progress of that moment. */
    private val context: () -> EvaluationContext,
    private val events: EventBus = EventBus(),
    visitNumber: Long = 0L
) {
    private val belts: BeltTraffic
    private val actorsById = map.actors.associateBy { it.id }
    private val routes: List<RouteTraffic>
    private val desk: MeetingDesk

    private val routeStages = map.routes.map { StagedElement(it.id, it.stages) }
    private val propStages = map.props.associate { it.id to StagedElement(it.id, it.stages) }
    private val buildingStages = map.buildings.associate { it.levelId to StagedElement(it.id, it.stages) }
    private val staged = routeStages + propStages.values + buildingStages.values

    private var isStale = false
    private var secondsSinceRead = 0f
    private val onEvent: (GameEvent) -> Unit = { isStale = true }

    private val shownActors = ArrayList<MapActorState>()
    private val shownMovers = ArrayList<MapMover>()

    /** Every item on every belt, far to near. */
    val cargo: List<BeltCargo> get() = belts.cargo

    /** Every actor on the map, far to near. */
    val actors: List<MapActorState> get() = shownActors

    /** Cargo and actors together, far to near. */
    val movers: List<MapMover> get() = shownMovers

    init {
        val first = context()
        belts = BeltTraffic(map, levels, first::levelSave, visitNumber)
        val meetingsById = map.meetings.associateBy { it.id }
        routes = map.routes.map { RouteTraffic(it, map.seed, visitNumber, actorsById, meetingsById, events) }
        desk = MeetingDesk(map.meetings, routes, events)
        staged.forEach { it.read(first) }
        configureRoutes(first)
        collect()
    }

    /** The map is on screen: it starts to hear events. */
    fun open() {
        events.subscribe(onEvent)
        events.publish(MapOpenedEvent)
    }

    fun close() {
        events.unsubscribe(onEvent)
    }

    /** The player clicked the building, prop or actor with this id. */
    fun clicked(elementId: String) {
        events.publish(MapElementClickedEvent(elementId))
    }

    /** A belt that does not run is still and empty. */
    fun isRunning(beltId: String): Boolean = belts.isRunning(beltId)

    /** Keeps these belts still and empty until a later call leaves them out. */
    fun holdBelts(beltIds: Set<String>) {
        belts.hold(beltIds)
        collect()
    }

    fun isPropVisible(propId: String): Boolean = propStages[propId]?.stage?.visible ?: true

    /** The action a stage gives the prop, if one does. */
    fun propAction(propId: String): String? = propStages[propId]?.stage?.action

    /** The action a stage gives the level's building, if one does. */
    fun buildingAction(levelId: String): String? = buildingStages[levelId]?.stage?.action

    fun update(deltaSeconds: Float) {
        secondsSinceRead += deltaSeconds
        if (isStale && secondsSinceRead >= READ_INTERVAL_SECONDS) readStages()
        belts.update(deltaSeconds)
        desk.finish(deltaSeconds)
        for (index in routes.indices) routes[index].move(deltaSeconds)
        desk.start()
        for (index in routes.indices) routes[index].spawn(deltaSeconds)
        collect()
    }

    private fun readStages() {
        isStale = false
        secondsSinceRead = 0f
        val now = context()
        val changed = staged.filter { it.read(now) }
        configureRoutes(now)
        changed.forEach { events.publish(MapStageChangedEvent(it.id)) }
    }

    private fun configureRoutes(context: EvaluationContext) {
        routes.forEachIndexed { index, traffic ->
            val route = traffic.route
            val stage = routeStages[index].stage
            traffic.configure(
                isVisible = stage?.visible ?: true,
                perMinute = perMinute(stage?.rate ?: route.rate, context),
                actorIds = stage?.actorIds ?: route.actorIds
            )
        }
    }

    private fun perMinute(rate: Rate, context: EvaluationContext): Float {
        val measured = rate.metric?.let { rate.perUnit * context.factoryMetrics(null).value(it) } ?: 0f
        val perMinute = rate.base + measured
        return (rate.max?.let { minOf(perMinute, it) } ?: perMinute).coerceAtLeast(0f)
    }

    private fun collect() {
        shownActors.clear()
        for (index in routes.indices) {
            val actors = routes[index].actors
            for (actor in actors.indices) shownActors.add(actors[actor])
        }
        shownActors.sortFarToNear()
        mergeFarToNear(belts.cargo, shownActors, shownMovers)
    }

    private companion object {
        const val READ_INTERVAL_SECONDS = 1f
    }
}
