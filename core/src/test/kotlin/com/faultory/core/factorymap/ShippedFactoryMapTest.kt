package com.faultory.core.factorymap

import com.faultory.core.TestAssets
import com.faultory.core.assets.AssetPaths
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.TerrainCatalog
import com.faultory.core.encounters.EncounterEngine
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.encounters.EventBus
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.LevelCompletedEvent
import com.faultory.core.encounters.MapActorEnteredEvent
import com.faultory.core.encounters.MapMeetingStartedEvent
import com.faultory.core.encounters.WorkforceReplacedEvent
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemoryEncounterProgressRepository
import com.faultory.core.save.InMemorySaveRepository
import java.time.MonthDay
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The factory map as shipped, read with the real catalogs. */
class ShippedFactoryMapTest {
    private val content = FileSystemContentSource(TestAssets.root).load()
    private val levels = content.levelCatalog.levels
    private val map = decode(AssetPaths.factoryMap, FactoryMap.serializer())

    private val saves = InMemorySaveRepository()
    private val eventBus = EventBus()
    private val published = mutableListOf<GameEvent>()
    private var today = MonthDay.of(6, 15)
    private val engine = EncounterEngine(
        encounterCatalog = content.encounterCatalog,
        conditionLibrary = content.conditionLibrary,
        progressRepository = InMemoryEncounterProgressRepository(),
        saveRepository = saves,
        eventBus = eventBus,
        levelIds = levels.map { it.id }
    )

    @Test
    fun `it has a building for every level and names only what exists`() {
        val terrains = decode(AssetPaths.terrainCatalog, TerrainCatalog.serializer()).terrains.map { it.id }
        val actorIds = map.actors.map { it.id }.toSet()

        assertEquals(levels.map { it.id }.toSet(), map.buildings.map { it.levelId }.toSet())
        assertTrue(map.routes.flatMap { it.actorIds }.all { it in actorIds })
        val painted = map.scenery.regions.map { it.terrain } +
            map.scenery.floorTerrain + map.scenery.outsideTerrain
        assertEquals(emptyList(), painted.filterNot { it in terrains })
        assertTrue(map.wallOpenings().size >= 4, "a staff gate and a truck gate")
    }

    @Test
    fun `replacing workers with automatic producers starts the protest and rehiring ends it`() {
        finishRun("gear-hall", workers = 5, automaticProducers = 0)
        finishRun("gear-hall", workers = 3, automaticProducers = 2)
        val scene = scene()
        run(scene, seconds = 30f)
        assertEquals(emptyList(), protesters(scene), "automation alone is no protest")

        eventBus.publish(WorkforceReplacedEvent(levelId = "gear-hall"))
        run(scene, seconds = 40f)

        assertTrue(protesters(scene).isNotEmpty())
        val protester = protesters(scene).first()
        val actions = mutableListOf<String>()
        run(scene, seconds = 30f) { actions += protester.action }
        val alternation = actions.filterIndexed { index, action -> index == 0 || actions[index - 1] != action }
        assertTrue(alternation.count { it == "protest" } >= 2, "$alternation")
        assertTrue(alternation.count { it == "walk" } >= 2, "$alternation")

        finishRun("gear-hall", workers = 6, automaticProducers = 2)
        eventBus.publish(LevelCompletedEvent(levelId = "gear-hall", starsEarned = 1, passed = true))
        run(scene, seconds = 60f)

        assertEquals(emptyList(), protesters(scene))
    }

    @Test
    fun `more good products give more trucks`() {
        val few = entered(run(goodProducts = 5), "truck")
        val many = entered(run(goodProducts = 200), "truck")

        assertTrue(few >= 1, "$few")
        assertTrue(many > few * 2, "$many against $few")
    }

    @Test
    fun `fewer workers give fewer staff`() {
        val lean = entered(run(workers = 2), "staff")
        val crowded = entered(run(workers = 8), "staff")

        assertTrue(lean in 1 until crowded, "$lean against $crowded")
        assertEquals(0, entered(run(workers = 0), "staff"))
    }

    @Test
    fun `a truck and two loaders meet at the dock`() {
        entered(run(goodProducts = 40), "truck")

        assertTrue(published.any { it is MapMeetingStartedEvent })
    }

    @Test
    fun `the winter decoration shows from the middle of December to the tenth of January`() {
        fun isShown(month: Int, day: Int): Boolean {
            today = MonthDay.of(month, day)
            return scene().isPropVisible("winter-tree")
        }

        assertTrue(isShown(12, 31))
        assertTrue(isShown(1, 1))
        assertTrue(isShown(12, 15))
        assertTrue(isShown(1, 10))
        assertFalse(isShown(7, 1))
        assertFalse(isShown(12, 14))
        assertFalse(isShown(1, 11))
    }

    private fun <T> decode(path: String, serializer: kotlinx.serialization.KSerializer<T>): T =
        FaultoryJson.instance.decodeFromString(serializer, TestAssets.root.resolve(path).readText())

    private fun scene(): FactoryMapScene {
        val scene = FactoryMapScene(
            map = map,
            levels = levels,
            context = {
                EvaluationContext(
                    saveRepository = saves,
                    encounterProgress = engine.progress,
                    conditionLibrary = content.conditionLibrary,
                    levelIds = levels.map { it.id },
                    dateSource = { today }
                )
            },
            events = eventBus
        )
        eventBus.subscribe { published += it }
        scene.open()
        return scene
    }

    private fun run(scene: FactoryMapScene, seconds: Float, onStep: () -> Unit = {}) {
        repeat((seconds / STEP).toInt()) {
            scene.update(STEP)
            onStep()
        }
    }

    private fun protesters(scene: FactoryMapScene) = scene.actors.filter { it.textId == "robot-protest" }

    /** Actors of the kind [prefix] that enter in three minutes of a factory whose only run is [stats]. */
    private fun entered(stats: CompletedRunStats, prefix: String): Int {
        save("wheel-works", stats)
        published.clear()
        val scene = scene()
        run(scene, seconds = 180f)
        scene.close()
        return published.filterIsInstance<MapActorEnteredEvent>().count { it.actorId.startsWith(prefix) }
    }

    private fun finishRun(levelId: String, workers: Int, automaticProducers: Int) {
        save(levelId, run(workers = workers, automaticProducers = automaticProducers))
    }

    private fun save(levelId: String, stats: CompletedRunStats) {
        saves.save(
            GameSave.forLevel(levelId, levelId, emptyList(), emptyList()).copy(lastCompletedRun = stats)
        )
    }

    private fun run(goodProducts: Int = 0, workers: Int = 0, automaticProducers: Int = 0) = CompletedRunStats(
        completedAtEpochMillis = 1L,
        goodProductsDelivered = goodProducts,
        faultyProductsDelivered = 0,
        starsEarned = 1,
        passed = true,
        productDeliveryStats = emptyList(),
        workers = workers,
        automaticProducers = automaticProducers
    )

    private companion object {
        const val STEP = 0.1f
    }
}
