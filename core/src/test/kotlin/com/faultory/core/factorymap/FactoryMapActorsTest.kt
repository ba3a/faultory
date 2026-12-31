package com.faultory.core.factorymap

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.EncounterCatalog
import com.faultory.core.encounters.EncounterEngine
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.encounters.EventBus
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.MapActorEnteredEvent
import com.faultory.core.encounters.MapActorLeftEvent
import com.faultory.core.encounters.MapElementClickedEvent
import com.faultory.core.encounters.MapMeetingEndedEvent
import com.faultory.core.encounters.MapMeetingStartedEvent
import com.faultory.core.encounters.MapOpenedEvent
import com.faultory.core.encounters.MapStageChangedEvent
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemoryEncounterProgressRepository
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.save.SaveRepository
import com.faultory.core.shop.CameraFraming
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class FactoryMapActorsTest {
    private val grounds = TileRect(0, 0, 60, 34)
    private val person = actor("person", MapActorKind.PERSON, speed = 2f)
    private val truck = actor("truck", MapActorKind.VEHICLE, speed = 3f, width = 2f)
    private val levels = listOf(
        LevelDefinition(
            id = "maker",
            shopAssetPath = "shops/maker.json",
            starThresholds = LevelStarThresholds(5, 10, 20),
            availableWorkerIds = emptyList(),
            availableMachineIds = emptyList()
        )
    )
    private var encounterProgress = EncounterProgress()

    @Test
    fun `more good products give more truck spawns`() {
        val map = mapOf(route("trucks", "truck", Rate(base = 1f, perUnit = 0.5f, metric = FactoryMetric.GOOD_PRODUCTS)))

        val few = entered(map, run(goodProducts = 2))
        val many = entered(map, run(goodProducts = 40))

        assertTrue(many > few * 3, "$many against $few")
    }

    @Test
    fun `fewer workers give fewer staff`() {
        val map = mapOf(route("staff", "person", Rate(base = 0f, perUnit = 2f, metric = FactoryMetric.WORKERS)))

        val crowded = entered(map, run(workers = 8))
        val lean = entered(map, run(workers = 2))

        assertTrue(lean in 1 until crowded, "$lean against $crowded")
        assertEquals(0, entered(map, run(workers = 0)))
    }

    @Test
    fun `the rate is limited by its max and the route by its maxActors`() {
        val limited = route("staff", "person", Rate(base = 600f, max = 6f))
        assertTrue(entered(mapOf(limited), run()) in 4..8)

        val rig = Rig(mapOf(route("staff", "person", Rate(base = 600f), maxActors = 3)))
        repeat(900) {
            rig.step()
            assertTrue(rig.scene.actors.size <= 3)
        }
        assertEquals(3, rig.scene.actors.size)
    }

    @Test
    fun `an actor walks its path, performs its stops and leaves at the end`() {
        val path = route(
            "staff",
            "person",
            Rate(base = 60f),
            maxActors = 1,
            stops = listOf(RouteStop(pathIndex = 1, seconds = 2f, action = "protest"))
        )
        val rig = Rig(mapOf(path))
        val seen = mutableListOf<String>()

        repeat(900) {
            rig.step()
            rig.scene.actors.firstOrNull { it.number == 0L }?.let { seen += it.action }
        }

        assertEquals(listOf("walk", "protest", "walk"), seen.withoutRepeats())
        assertTrue(rig.published.filterIsInstance<MapActorLeftEvent>().isNotEmpty())
    }

    @Test
    fun `a looping route alternates its stops and circle and leaves by walking back when its stage ends`() {
        val rig = Rig(mapOf(protest()))
        encounterProgress = encounterProgress.withTriggered("protest")
        rig.wake()
        rig.run(seconds = 5f)
        val protester = rig.scene.actors.single()
        val actions = mutableListOf<String>()
        repeat(900) {
            rig.step()
            actions += protester.action
        }

        val alternation = actions.withoutRepeats()
        assertTrue(alternation.count { it == "protest" } >= 3, "$alternation")
        assertTrue(alternation.zipWithNext().all { (a, b) -> a != b && (a == "protest" || b == "protest") })

        encounterProgress = EncounterProgress()
        rig.wake()
        var walkedBack = false
        repeat(900) {
            rig.step()
            walkedBack = walkedBack || protester.isReturning && protester.x < 8f
        }

        assertTrue(walkedBack)
        assertEquals(emptyList(), rig.scene.actors)
        assertEquals(1, rig.published.filterIsInstance<MapActorLeftEvent>().size)
    }

    @Test
    fun `each actor's lap is shifted by its hash`() {
        val rig = Rig(mapOf(protest().copy(maxActors = 3, rate = Rate(base = 120f), stages = emptyList())))
        rig.run(seconds = 30f)

        val columns = rig.scene.actors.map { it.x }
        val rows = rig.scene.actors.map { it.y }

        assertEquals(3, rig.scene.actors.size)
        assertTrue(columns.toSet().size > 1 || rows.toSet().size > 1)
    }

    @Test
    fun `the last stage that holds wins, and a change is published`() {
        val prop = MapProp(
            "tree",
            TileCoordinate(1, 1),
            MapSize(1f, 1f),
            "tree",
            "#00FF00",
            stages = listOf(
                Stage(Condition.Always, visible = false),
                Stage(Condition.EncounterTriggered("winter"), visible = true, action = "working")
            )
        )
        val rig = Rig(mapOf().copy(props = listOf(prop)))

        assertEquals(false, rig.scene.isPropVisible("tree"))
        encounterProgress = encounterProgress.withTriggered("winter")
        rig.wake()
        rig.run(seconds = 2f)

        assertEquals(true, rig.scene.isPropVisible("tree"))
        assertEquals("working", rig.scene.propAction("tree"))
        assertEquals(listOf(MapStageChangedEvent("tree")), rig.published.filterIsInstance<MapStageChangedEvent>())
    }

    @Test
    fun `conditions are read again after an event, at most once a second`() {
        var reads = 0
        val rig = Rig(mapOf(), onRead = { reads++ })
        assertEquals(1, reads)

        rig.run(seconds = 3f)
        assertEquals(2, reads, "the opening event is read once")

        repeat(120) {
            rig.wake()
            rig.step()
        }
        assertTrue(reads in 3..5, "$reads reads")
    }

    @Test
    fun `a meeting starts when every role is present and plays the role actions`() {
        val rig = Rig(meetingMap(loaderStart = 2))
        var together = false

        repeat(1200) {
            rig.step()
            val actions = rig.scene.actors.map { it.action }
            together = together || actions.containsAll(listOf("loading", "load"))
        }

        assertTrue(together)
        assertTrue(rig.published.filterIsInstance<MapMeetingStartedEvent>().isNotEmpty())
        assertTrue(rig.published.filterIsInstance<MapMeetingEndedEvent>().isNotEmpty())
    }

    @Test
    fun `no meeting blocks a route longer than maxWaitSeconds`() {
        val alone = meetingMap(loaderStart = 2).let { it.copy(routes = it.routes.take(1)) }
        val rig = Rig(alone)
        val waits = mutableMapOf<Long, Int>()

        repeat(3600) {
            rig.step()
            rig.scene.actors.filter { it.isWaiting }.forEach { waits.merge(it.number, 1, Int::plus) }
        }

        assertTrue(waits.isNotEmpty())
        assertTrue(waits.values.all { it * STEP <= MAX_WAIT + 2 * STEP }, "$waits")
        assertTrue(rig.published.filterIsInstance<MapActorLeftEvent>().size > 1)
    }

    @Test
    fun `actors gain and lose speed little by little, at a stop, in a queue and on turning back`() {
        val stop = listOf(RouteStop(pathIndex = 1, seconds = 4f))
        assertEases(Rig(mapOf(route("staff", "person", Rate(base = 30f), stops = stop))), person, easeSeconds = 0.5f)
        assertEases(Rig(mapOf(route("trucks", "truck", Rate(base = 20f), stops = stop))), truck, easeSeconds = 1f)
        assertEases(Rig(meetingMap(loaderStart = 2)), truck, easeSeconds = 1f)
        assertEases(Rig(mapOf(truckLoop(width = 10, height = 8))), truck, easeSeconds = 1f)

        encounterProgress = encounterProgress.withTriggered("protest")
        val protest = Rig(mapOf(protest()))
        assertEases(protest, person, easeSeconds = 0.5f) { tick ->
            if (tick == PROTEST_ENDS_AT) {
                encounterProgress = EncounterProgress()
                protest.wake()
            }
        }
        assertEquals(emptyList(), protest.scene.actors)
    }

    @Test
    fun `a truck slows for a corner but not on a straight, and a person for neither`() {
        val corner = listOf(TileCoordinate(0, 0), TileCoordinate(5, 0), TileCoordinate(10, 0), TileCoordinate(10, 10))

        val truckSpeeds = speedsAlong(corner, "truck")
        assertEquals(truck.speed, truckSpeeds.getValue(5), ROUNDING)
        assertEquals(truck.speed / 2f, truckSpeeds.getValue(10), 0.1f)
        assertEquals(truck.speed, truckSpeeds.getValue(15), ROUNDING)
        assertTrue(speedsAlong(corner, "person").values.all { abs(it - person.speed) < ROUNDING })

        val uTurn = listOf(TileCoordinate(0, 0), TileCoordinate(10, 0), TileCoordinate(0, 0))
        assertTrue(speedsAlong(uTurn, "truck").getValue(10) < 0.2f)
    }

    @Test
    fun `a lap of no length does not hang the map`() {
        val point = TileCoordinate(5, 0)
        val still = route("still", "truck", Rate(base = 60f), maxActors = 1)
            .copy(path = listOf(TileCoordinate(0, 0), point, point, point), loopFromIndex = 1)

        val rig = Rig(mapOf(still))
        rig.run(seconds = 10f)

        assertEquals(5.5f, rig.scene.actors.single().x)
    }

    /** The slowest speed of the first actor on [path] around each whole tile it has travelled. */
    private fun speedsAlong(path: List<TileCoordinate>, actorId: String): Map<Int, Float> {
        val rig = Rig(mapOf(route("bend", actorId, Rate(base = 60f), maxActors = 1).copy(path = path)))
        val slowest = HashMap<Int, Float>()
        var before: Float? = null
        repeat(EASE_TICKS) {
            rig.step()
            val state = rig.scene.actors.firstOrNull { it.number == 0L } ?: return@repeat
            before?.let { slowest.merge(state.travelled.roundToInt(), (state.travelled - it) / STEP, ::minOf) }
            before = state.travelled
        }
        return slowest
    }

    private fun assertEases(rig: Rig, actor: MapActor, easeSeconds: Float, onTick: (Int) -> Unit = {}) {
        val speeds = HashMap<String, Float>()
        val travelled = HashMap<String, Float>()
        var starts = 0
        val jumps = mutableListOf<String>()
        repeat(EASE_TICKS) { tick ->
            onTick(tick)
            rig.step()
            for (state in rig.scene.actors.filter { it.actor == actor }) {
                val before = travelled.put(state.animationId, state.travelled) ?: continue
                val speed = (state.travelled - before) / STEP
                val last = speeds.put(state.animationId, speed) ?: continue
                if (last == 0f && speed > 0f) starts++
                val change = abs(speed - last)
                // The last step before a stand is cut short, hence twice.
                if (change > 2f * actor.speed / easeSeconds * STEP + ROUNDING) {
                    jumps += "tick $tick ${state.animationId}: $last to $speed"
                }
            }
        }
        assertEquals(emptyList(), jumps)
        assertTrue(starts > 0, "nobody stopped and went on")
    }

    @Test
    fun `vehicles keep a gap on one route`() {
        val slow = route(
            "trucks",
            "truck",
            Rate(base = 120f),
            maxActors = 6,
            stops = listOf(RouteStop(pathIndex = 1, seconds = 4f))
        )
        val rig = Rig(mapOf(slow))

        repeat(1800) {
            rig.step()
            val columns = rig.scene.actors.map { it.x }.sorted()
            columns.zipWithNext().forEach { (behind, ahead) ->
                assertTrue(ahead - behind >= 2f - 0.01f, "$columns")
            }
        }
    }

    @Test
    fun `vehicles keep a gap on a looping route, also after a lap`() {
        val rig = Rig(mapOf(truckLoop(width = 10, height = 8)))
        var closest = Float.MAX_VALUE

        repeat(TEN_MINUTES_OF_STEPS / 5) {
            rig.step()
            val trucks = rig.scene.actors
            trucks.indices.forEach { a ->
                (a + 1 until trucks.size).forEach { b ->
                    closest = minOf(closest, hypot(trucks[a].x - trucks[b].x, trucks[a].y - trucks[b].y))
                }
            }
        }
        val before = rig.scene.actors.map { it.x to it.y }
        rig.run(seconds = 5f)

        assertEquals(6, rig.scene.actors.size)
        assertNotEquals(before, rig.scene.actors.map { it.x to it.y })
        // Round a corner the straight distance is shorter than the one along the route.
        assertTrue(closest >= 2.5f / sqrt(2f) - 0.01f, "$closest")
    }

    @Test
    fun `a loop takes only the vehicles that leave it room to move`() {
        val rig = Rig(mapOf(truckLoop(width = 3, height = 1)))

        rig.run(seconds = 30f)
        val before = rig.scene.actors.map { it.x to it.y }
        rig.run(seconds = 1f)

        assertEquals(3, rig.scene.actors.size)
        assertNotEquals(before, rig.scene.actors.map { it.x to it.y })
    }

    @Test
    fun `the same seed, visit number and state give the same scene`() {
        fun trace(seed: Long, visit: Long): List<String> {
            val map = meetingMap(loaderStart = 2).copy(seed = seed)
            val rig = Rig(map, visitNumber = visit)
            return List(900) {
                rig.step()
                rig.scene.actors.joinToString { "${it.animationId} ${it.x} ${it.y} ${it.action}" }
            }
        }

        assertEquals(trace(seed = 7L, visit = 3L), trace(seed = 7L, visit = 3L))
        assertNotEquals(trace(seed = 7L, visit = 3L), trace(seed = 7L, visit = 4L))
        assertNotEquals(trace(seed = 7L, visit = 3L), trace(seed = 8L, visit = 3L))
    }

    @Test
    fun `ten simulated minutes change no level save`() {
        val save = run(goodProducts = 20, workers = 4)
        val saves = RecordingSaves(InMemorySaveRepository(mapOf("maker" to save)))
        val bus = EventBus()
        val engine = EncounterEngine(
            encounterCatalog = EncounterCatalog(),
            conditionLibrary = ConditionLibrary(),
            progressRepository = InMemoryEncounterProgressRepository(),
            saveRepository = saves,
            eventBus = bus,
            levelIds = listOf("maker")
        )
        val scene = FactoryMapScene(
            meetingMap(loaderStart = 2),
            levels,
            { EvaluationContext(saves, engine.progress, ConditionLibrary(), levelIds = listOf("maker")) },
            bus
        )
        scene.open()

        repeat(TEN_MINUTES_OF_STEPS) { scene.update(STEP) }

        assertEquals(0, saves.writes)
        assertEquals(save, saves.load("maker"))
        assertTrue((engine.progress.counters["map.actorEntered.__all__.actor.truck"] ?: 0L) > 0L)
        assertEquals(1L, engine.progress.counters["map.opened.__all__"])
    }

    @Test
    fun `a closed scene hears no more events, and a click is published`() {
        var reads = 0
        val rig = Rig(mapOf(), onRead = { reads++ })
        rig.scene.clicked("tree")
        rig.run(seconds = 2f)
        val before = reads

        rig.scene.close()
        rig.wake()
        rig.run(seconds = 2f)

        assertEquals(before, reads)
        assertTrue(MapElementClickedEvent("tree") in rig.published)
        assertTrue(MapOpenedEvent in rig.published)
    }

    @Test
    fun `sixty actors run headless and stay listed far to near`() {
        val crowd = (0 until 6).map { lane ->
            MapRoute(
                "lane$lane",
                listOf(TileCoordinate(0, lane * 3), TileCoordinate(59, lane * 3)),
                listOf("person"),
                Rate(base = 600f),
                maxActors = 10
            )
        }
        val rig = Rig(mapOf(*crowd.toTypedArray()))

        rig.run(seconds = 20f)

        assertEquals(60, rig.scene.actors.size)
        assertEquals(rig.scene.actors.map { it.y }.sortedDescending(), rig.scene.actors.map { it.y })
        assertEquals(60, rig.scene.movers.size)
        repeat(TEN_MINUTES_OF_STEPS) { rig.scene.update(STEP) }
        assertTrue(rig.scene.actors.all { it.x in 0f..60f && abs(it.y % 3f - 0.5f) < 0.01f })
    }

    private inner class Rig(
        map: FactoryMap,
        saves: SaveRepository = InMemorySaveRepository(),
        visitNumber: Long = 0L,
        onRead: () -> Unit = {}
    ) {
        private val bus = EventBus()
        val published = mutableListOf<GameEvent>()
        val scene: FactoryMapScene

        init {
            bus.subscribe { published += it }
            scene = FactoryMapScene(
                map,
                levels,
                {
                    onRead()
                    EvaluationContext(saves, encounterProgress, ConditionLibrary(), levelIds = listOf("maker"))
                },
                bus,
                visitNumber
            )
            scene.open()
        }

        /** Any event makes the scene read its conditions again. */
        fun wake() = bus.publish(MapActorEnteredEvent("anyone"))

        fun step() = scene.update(STEP)

        fun run(seconds: Float) = repeat((seconds / STEP).toInt()) { step() }
    }

    private fun entered(map: FactoryMap, save: GameSave): Int {
        val rig = Rig(map, InMemorySaveRepository(mapOf("maker" to save)))
        rig.run(seconds = 60f)
        return rig.published.count { it is MapActorEnteredEvent }
    }

    private fun mapOf(vararg routes: MapRoute) = FactoryMap(
        grounds = grounds,
        camera = CameraFraming(grounds, grounds),
        seed = 7L,
        actors = listOf(person, truck),
        routes = routes.toList()
    )

    private fun protest() = route(
        "protest",
        "person",
        Rate(base = 0f),
        maxActors = 1,
        stops = listOf(RouteStop(pathIndex = 1, seconds = 1f, action = "protest")),
        stages = listOf(Stage(Condition.EncounterTriggered("protest"), rate = Rate(base = 60f)))
    ).copy(
        path = listOf(
            TileCoordinate(2, 5),
            TileCoordinate(10, 5),
            TileCoordinate(12, 5),
            TileCoordinate(12, 7),
            TileCoordinate(10, 7),
            TileCoordinate(10, 5)
        ),
        loopFromIndex = 1
    )

    /** A stem of four tiles into a rectangle of [width] by [height], with a stop on the first side. */
    private fun truckLoop(width: Int, height: Int) = route(
        "loop",
        "truck",
        Rate(base = 120f),
        maxActors = 6,
        stops = listOf(RouteStop(pathIndex = 2, seconds = 3f))
    ).copy(
        path = listOf(
            TileCoordinate(0, 0),
            TileCoordinate(4, 0),
            TileCoordinate(4 + width, 0),
            TileCoordinate(4 + width, height),
            TileCoordinate(4, height),
            TileCoordinate(4, 0)
        ),
        loopFromIndex = 1
    )

    private fun meetingMap(loaderStart: Int) = mapOf(
        route(
            "trucks",
            "truck",
            Rate(base = 6f),
            maxActors = 2,
            stops = listOf(RouteStop(pathIndex = 1, meetingId = "dock", role = "truck"))
        ),
        route(
            "loaders",
            "person",
            Rate(base = 12f),
            maxActors = 2,
            stops = listOf(RouteStop(pathIndex = 1, meetingId = "dock", role = "loader"))
        ).let { it.copy(path = it.path.map { point -> point.copy(y = point.y + loaderStart) }) }
    ).copy(
        meetings = listOf(
            MapMeeting(
                "dock",
                listOf(MeetingRole("truck", "loading"), MeetingRole("loader", "load")),
                seconds = 2f,
                maxWaitSeconds = MAX_WAIT
            )
        )
    )

    private fun route(
        id: String,
        actorId: String,
        rate: Rate,
        maxActors: Int = 20,
        stops: List<RouteStop> = emptyList(),
        stages: List<Stage> = emptyList()
    ) = MapRoute(
        id = id,
        path = listOf(TileCoordinate(0, 0), TileCoordinate(10, 0), TileCoordinate(20, 0)),
        actorIds = listOf(actorId),
        rate = rate,
        maxActors = maxActors,
        stops = stops,
        stages = stages
    )

    private fun actor(id: String, kind: MapActorKind, speed: Float, width: Float = 1f) =
        MapActor(id, kind, "skin_$id", speed, MapSize(width, 1f), "#808080")

    private fun run(goodProducts: Int = 0, workers: Int = 0) =
        GameSave.forLevel("maker", "shop", emptyList(), emptyList()).copy(
            lastCompletedRun = CompletedRunStats(
                completedAtEpochMillis = 1L,
                goodProductsDelivered = goodProducts,
                faultyProductsDelivered = 0,
                starsEarned = 0,
                passed = true,
                productDeliveryStats = emptyList(),
                workers = workers
            )
        )

    private fun <T> List<T>.withoutRepeats(): List<T> =
        filterIndexed { index, item -> index == 0 || this[index - 1] != item }

    private class RecordingSaves(private val inner: SaveRepository) : SaveRepository by inner {
        var writes = 0

        override fun save(save: GameSave) {
            writes++
            inner.save(save)
        }
    }

    private companion object {
        const val STEP = 1f / 60f
        const val MAX_WAIT = 3f
        const val EASE_TICKS = 3600
        const val PROTEST_ENDS_AT = 1500

        /** Tiles a second that rounding of the distance walked may add. */
        const val ROUNDING = 0.01f
        const val TEN_MINUTES_OF_STEPS = 36_000
    }
}
