package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.content.MachineRecipe
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.encounters.EventBus
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.LevelCompletedEvent
import com.faultory.core.encounters.PrepEndCause
import com.faultory.core.encounters.PrepEndedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.WorkforceReplacedEvent
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.InMemoryTutorialProgressRepository
import com.faultory.core.save.DayProgress
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.save.ProductDeliveryStats
import com.faultory.core.save.GameSave
import com.faultory.core.save.SaveRepository
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.TileCoordinate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShiftLifecycleControllerTest {
    private val blueprint = ShopBlueprint(
        id = "shop",
        displayName = "Shop",
        qualityThresholdPercent = 90f,
        shiftLengthSeconds = 10f,
        conveyorBelts = emptyList(),
        machineSlots = emptyList(),
        workerSpawnPoints = emptyList()
    )
    private val level = LevelDefinition(
        id = "lvl",
        shopAssetPath = "s.json",
        starThresholds = LevelStarThresholds(5, 10, 15),
        availableWorkerIds = emptyList(),
        availableMachineIds = emptyList()
    )

    private fun shopFloor(): ShopFloor = ShopFloor(
        blueprint = blueprint,
        machineSpecsById = emptyMap()
    )

    private fun controller(
        shopFloor: ShopFloor = shopFloor(),
        host: RecordingHost = RecordingHost(),
        startingCash: Int = 0,
        stepSeconds: Float = GameConfig.simulationStepSeconds,
        day: DayProgress = DayProgress(hasStarted = true),
        events: ShopFloorEvents = ShopFloorEvents(),
        save: GameSave = GameSave.forLevel(level.id, blueprint.id, emptyList(), emptyList(), startingCash)
            .let { it.copy(activeShift = it.activeShift.copy(day = day)) }
    ): Pair<ShiftLifecycleController, RecordingHost> {
        val ctrl = ShiftLifecycleController(
            host = host,
            level = level,
            nextLevel = null,
            shopFloor = shopFloor,
            workerProfilesById = emptyMap(),
            initialSave = save,
            events = events,
            stepSeconds = stepSeconds
        )
        return ctrl to host
    }

    @Test
    fun `tick advances dayDirector elapsed time`() {
        val (ctrl, _) = controller()

        ctrl.tick(3f)

        assertEquals(3f, ctrl.dayDirector.elapsedSeconds, absoluteTolerance = 0.001f)
    }

    @Test
    fun `tick caps at shift length`() {
        val (ctrl, _) = controller()

        ctrl.tick(100f)

        assertEquals(10f, ctrl.dayDirector.elapsedSeconds, absoluteTolerance = 0.001f)
    }

    @Test
    fun `tick returns 0 after shift is ended`() {
        val (ctrl, _) = controller()
        ctrl.tick(10f)
        ctrl.finalizeIfNeeded()

        val delta = ctrl.tick(1f)

        assertEquals(0f, delta)
    }

    @Test
    fun `finalizeIfNeeded returns false before shift is complete`() {
        val (ctrl, _) = controller()

        assertFalse(ctrl.finalizeIfNeeded())
        assertFalse(ctrl.isShiftEnded)
    }

    @Test
    fun `finalizeIfNeeded sets isShiftEnded and persists when shift is complete`() {
        val (ctrl, host) = controller()
        ctrl.tick(10f)

        val finalized = ctrl.finalizeIfNeeded()

        assertTrue(finalized)
        assertTrue(ctrl.isShiftEnded)
        assertTrue(host.savedGames.isNotEmpty())
    }

    @Test
    fun `finalizeIfNeeded records completed run stats on the save`() {
        val (ctrl, host) = controller()
        ctrl.tick(10f)
        ctrl.finalizeIfNeeded()

        assertNotNull(host.savedGames.last().lastCompletedRun)
    }

    @Test
    fun `a failed replay keeps the best stars and what they unlocked`() {
        val (first, firstHost) = controller(day = DayProgress(deliveredGoodProducts = 10, hasStarted = true))
        first.tick(10f)
        first.finalizeIfNeeded()
        assertEquals(2, firstHost.savedGames.last().bestStars)

        first.replayLevel()
        val replayed = firstHost.savedGames.last()
        assertEquals(2, replayed.bestStars)

        val failedDay = DayProgress(
            deliveredFaultyProducts = 3,
            hasStarted = true,
            productDeliveryStats = listOf(ProductDeliveryStats("wheel", productionDefectCount = 3))
        )
        val failedReplay = replayed.copy(activeShift = replayed.activeShift.copy(day = failedDay))
        val (second, secondHost) = controller(save = failedReplay)
        second.tick(10f)
        second.finalizeIfNeeded()

        val saved = secondHost.savedGames.last()
        assertEquals(2, saved.bestStars)
        assertEquals(0, saved.lastCompletedRun?.starsEarned)
        assertEquals(failedDay.productDeliveryStats, saved.lastCompletedRun?.productDeliveryStats)

        val context = EvaluationContext(
            saveRepository = InMemorySaveRepository().apply { save(saved) },
            encounterProgress = EncounterProgress(),
            conditionLibrary = ConditionLibrary()
        )
        assertTrue(Condition.LevelCompleted(level.id, minStars = 2).evaluate(context))
        assertFalse(Condition.LevelNotCompleted(level.id).evaluate(context))
    }

    @Test
    fun `a passed run records when it passed and a failed replay keeps that`() {
        val (first, firstHost) = controller(day = DayProgress(deliveredGoodProducts = 10, hasStarted = true))
        first.tick(10f)
        first.finalizeIfNeeded()
        val passed = firstHost.savedGames.last()
        assertEquals(passed.lastCompletedRun?.completedAtEpochMillis, passed.lastPassedAtEpochMillis)
        assertNotNull(passed.lastPassedAtEpochMillis)

        first.replayLevel()
        val (second, secondHost) = controller(save = firstHost.savedGames.last())
        second.startShift()
        second.tick(10f)
        second.finalizeIfNeeded()

        val failed = secondHost.savedGames.last()
        assertEquals(false, failed.lastCompletedRun?.passed)
        assertEquals(passed.lastPassedAtEpochMillis, failed.lastPassedAtEpochMillis)
    }

    @Test
    fun `a failed first run records no pass`() {
        val (ctrl, host) = controller()
        ctrl.tick(10f)
        ctrl.finalizeIfNeeded()

        assertNull(host.savedGames.last().lastPassedAtEpochMillis)
    }

    @Test
    fun `finalizeIfNeeded is idempotent after first call`() {
        val (ctrl, host) = controller()
        ctrl.tick(10f)
        ctrl.finalizeIfNeeded()
        val saveCount = host.savedGames.size

        assertFalse(ctrl.finalizeIfNeeded())
        assertEquals(saveCount, host.savedGames.size)
    }

    @Test
    fun `a finished shift opened again is not completed a second time`() {
        val (published, events) = feed()
        val (first, host) = controller(events = events)
        first.tick(10f)
        first.finalizeIfNeeded()
        val saved = host.savedGames.last()

        val (reopened, reopenedHost) = controller(save = saved, events = events)

        assertTrue(reopened.finalizeIfNeeded())
        assertTrue(reopened.isShiftEnded)
        assertEquals(saved.lastCompletedRun, reopened.currentSave.lastCompletedRun)
        assertEquals(0, reopenedHost.savedGames.size)
        assertEquals(1, published.filterIsInstance<LevelCompletedEvent>().size)
    }

    @Test
    fun `a shift saved complete but never reported is still completed once`() {
        val (published, events) = feed()
        val (ctrl, _) = controller(day = DayProgress(elapsedSeconds = 10f, hasStarted = true), events = events)

        ctrl.finalizeIfNeeded()

        assertEquals(1, published.filterIsInstance<LevelCompletedEvent>().size)
    }

    @Test
    fun `a finished run records its staff without cleaners and QA gates`() {
        val (ctrl, host) = controller(shopFloor = staffedFloor(workers = 2, automaticProducers = 1))

        ctrl.tick(10f)
        ctrl.finalizeIfNeeded()

        val run = assertNotNull(host.savedGames.last().lastCompletedRun)
        assertEquals(2, run.workers)
        assertEquals(1, run.automaticProducers)
    }

    @Test
    fun `workforce replaced needs fewer workers and more machines across the whole factory`() {
        // The other level keeps 2 workers; this level had 2 workers and 1 machine.
        fun replaced(workers: Int, machines: Int): Boolean {
            val (published, events) = feed()
            val host = RecordingHost().apply {
                levelIds = listOf(level.id, "other")
                stored["other"] = GameSave.forLevel("other", "other", emptyList(), emptyList())
                    .copy(lastCompletedRun = run(workers = 2, automaticProducers = 0))
            }
            val save = GameSave.forLevel(level.id, blueprint.id, emptyList(), emptyList())
                .copy(lastCompletedRun = run(workers = 2, automaticProducers = 1))
            val (ctrl, _) = controller(
                shopFloor = staffedFloor(workers, machines),
                host = host,
                events = events,
                save = save.copy(activeShift = save.activeShift.copy(day = DayProgress(hasStarted = true)))
            )
            ctrl.tick(10f)
            ctrl.finalizeIfNeeded()
            return published.any { it == WorkforceReplacedEvent(level.id) }
        }

        assertTrue(replaced(workers = 1, machines = 2))
        assertFalse(replaced(workers = 1, machines = 1))
        assertFalse(replaced(workers = 2, machines = 2))
        assertFalse(replaced(workers = 3, machines = 0))
    }

    private fun run(workers: Int, automaticProducers: Int) = CompletedRunStats(
        completedAtEpochMillis = 0,
        goodProductsDelivered = 0,
        faultyProductsDelivered = 0,
        starsEarned = 0,
        passed = false,
        productDeliveryStats = emptyList(),
        workers = workers,
        automaticProducers = automaticProducers
    )

    /** [workers] hired and [automaticProducers] machines, beside a cleaner, a QA gate and a manual press. */
    private fun staffedFloor(workers: Int, automaticProducers: Int): ShopFloor {
        fun spec(id: String, type: MachineType, manuality: Manuality) = MachineSpec(
            id = id,
            level = 1,
            type = type,
            manuality = manuality,
            skin = id,
            installCost = 0,
            operationDurationSeconds = 1f,
            recipe = MachineRecipe(inputs = emptyList(), outputProductId = "wheel", durationSeconds = 100f)
        )
        val specs = listOf(
            spec("auto", MachineType.PRODUCER, Manuality.AUTOMATIC),
            spec("manual", MachineType.PRODUCER, Manuality.HUMAN_OPERATED),
            spec("gate", MachineType.QA, Manuality.AUTOMATIC)
        )
        val machineIds = List(automaticProducers) { "auto" } + "manual" + "gate"
        val machines = machineIds.mapIndexed { index, catalogId ->
            PlacedShopObject.Machine("m$index", catalogId, TileCoordinate(index * 2, 5))
        }
        val staff = List(workers) { PlacedShopObject.Worker("w$it", "hand", TileCoordinate(it, 1)) }
        val cleaner = PlacedShopObject.Worker(
            "c", "cleaner", TileCoordinate(8, 1), workerRole = WorkerRole.CLEANER, isSpawned = true
        )
        return ShopFloor(
            blueprint = blueprint,
            machineSpecsById = specs.associateBy { it.id },
            snapshot = ShopFloorSnapshot(placements = staff + machines + cleaner)
        )
    }

    @Test
    fun `persist saves the current state via host`() {
        val (ctrl, host) = controller()

        ctrl.persist()

        assertEquals(1, host.savedGames.size)
    }

    @Test
    fun `persist writes both the day and floor slices onto the saved shift`() {
        val placedWorker = PlacedShopObject.Worker(
            id = "worker-1",
            catalogId = "line-inspector",
            position = TileCoordinate(1, 1),
            workerRole = WorkerRole.PRODUCER_OPERATOR
        )
        val (ctrl, host) = controller(
            shopFloor = ShopFloor(
                blueprint = blueprint,
                machineSpecsById = emptyMap(),
                snapshot = ShopFloorSnapshot(placements = listOf(placedWorker))
            )
        )

        ctrl.tick(3f)
        ctrl.persist()

        val savedShift = host.savedGames.last().activeShift
        assertEquals(3f, savedShift.day.elapsedSeconds, absoluteTolerance = 0.001f)
        assertEquals(listOf(placedWorker), savedShift.floor.placements)
    }

    @Test
    fun `persistIfNeededOnHide does nothing when not dirty`() {
        val (ctrl, host) = controller()

        ctrl.persistIfNeededOnHide()

        assertEquals(0, host.savedGames.size)
    }

    @Test
    fun `persistIfNeededOnHide saves when dirty`() {
        val (ctrl, host) = controller()
        ctrl.markDirty()

        ctrl.persistIfNeededOnHide()

        assertEquals(1, host.savedGames.size)
    }

    @Test
    fun `markDirty followed by autosave interval triggers a persist`() {
        val (ctrl, host) = controller()

        ctrl.markDirty()
        repeat(6) { ctrl.tick(1f) }

        assertTrue(host.savedGames.isNotEmpty())
    }

    @Test
    fun `tick reaches the same elapsed time regardless of how the same total delta is split across frames`() {
        val (ctrl60, _) = controller()
        repeat(360) { ctrl60.tick(1f / 60f) }
        val (ctrl10, _) = controller()
        repeat(60) { ctrl10.tick(0.1f) }
        val (ctrl1, _) = controller()
        repeat(6) { ctrl1.tick(1f) }

        assertEquals(ctrl60.dayDirector.elapsedSeconds, ctrl10.dayDirector.elapsedSeconds, absoluteTolerance = 0.001f)
        assertEquals(ctrl60.dayDirector.elapsedSeconds, ctrl1.dayDirector.elapsedSeconds, absoluteTolerance = 0.001f)
    }

    @Test
    fun `a single hitch frame runs multiple fixed sub-steps instead of one big step`() {
        val (ctrl, _) = controller()

        val advanced = ctrl.tick(0.1f) // mirrors ShopFloorScreen.MAX_FRAME_DELTA_SECONDS

        assertTrue(advanced <= 0.1f + 0.001f)
        assertTrue(ctrl.lastTickSubStepCount >= 6)
    }

    @Test
    fun `a sub-step remainder carries across tick calls`() {
        val (ctrl, _) = controller()

        val first = ctrl.tick(0.01f)
        val second = ctrl.tick(0.01f)

        assertEquals(0f, first)
        assertEquals(GameConfig.simulationStepSeconds, second, absoluteTolerance = 0.0001f)
    }

    private fun feed(): Pair<MutableList<GameEvent>, ShopFloorEvents> {
        val published = mutableListOf<GameEvent>()
        val bus = EventBus().apply { subscribe { published += it } }
        return published to ShopFloorEvents(bus) { level.id }
    }

    @Test
    fun `during prep the simulation steps but the clock stands still`() {
        val (ctrl, _) = controller(day = DayProgress())

        val advanced = ctrl.tick(1f)

        assertEquals(0f, advanced)
        assertEquals(60, ctrl.lastTickSubStepCount)
        assertEquals(0f, ctrl.dayDirector.elapsedSeconds)
        assertFalse(ctrl.dayDirector.hasStarted)
    }

    @Test
    fun `startShift starts the clock and publishes PrepEndedEvent once`() {
        val (published, events) = feed()
        val (ctrl, _) = controller(day = DayProgress(), events = events)

        ctrl.startShift()
        ctrl.startShift()
        ctrl.tick(3f)

        assertEquals(3f, ctrl.dayDirector.elapsedSeconds, absoluteTolerance = 0.001f)
        assertEquals(
            listOf<GameEvent>(PrepEndedEvent(PrepEndCause.BUTTON, level.id)),
            published.filterIsInstance<PrepEndedEvent>()
        )
    }

    @Test
    fun `the running phase survives a save and reload and publishes nothing again`() {
        val (first, host) = controller(day = DayProgress())
        first.persist()
        assertFalse(host.savedGames.last().activeShift.day.hasStarted)
        first.startShift()
        first.persist()

        val (published, events) = feed()
        val (reloaded, _) = controller(save = host.savedGames.last(), events = events)
        reloaded.startShift()

        assertTrue(reloaded.dayDirector.hasStarted)
        assertTrue(published.isEmpty())
    }

    @Test
    fun `a paused tick runs and accumulates nothing, and leaving or reloading clears pause`() {
        val (ctrl, host) = controller()
        ctrl.togglePause()

        ctrl.tick(3f)
        assertEquals(0, ctrl.lastTickSubStepCount)
        assertEquals(0f, ctrl.dayDirector.elapsedSeconds)

        ctrl.togglePause()
        ctrl.tick(1f)
        assertEquals(1f, ctrl.dayDirector.elapsedSeconds, absoluteTolerance = 0.001f)

        ctrl.togglePause()
        ctrl.markDirty()
        ctrl.leave()
        assertFalse(ctrl.isPaused)
        assertFalse(controller(save = host.savedGames.last()).first.isPaused)
    }

    @Test
    fun `shift end clears pause and it cannot be set again`() {
        val (ctrl, _) = controller()
        ctrl.tick(10f)
        ctrl.togglePause()

        ctrl.finalizeIfNeeded()
        assertFalse(ctrl.isPaused)

        ctrl.togglePause()
        assertFalse(ctrl.isPaused)
    }

    private fun assertEquals(expected: Float, actual: Float, absoluteTolerance: Float) {
        val diff = kotlin.math.abs(expected - actual)
        if (diff > absoluteTolerance) {
            throw AssertionError("Expected $expected but was $actual (tolerance $absoluteTolerance)")
        }
    }
}

private class RecordingHost : ShiftLifecycleHost {
    val savedGames = mutableListOf<GameSave>()
    val openedLevels = mutableListOf<LevelDefinition>()
    var openedFactoryMap = false

    override val tutorialProgressRepository = InMemoryTutorialProgressRepository()
    override var levelIds: List<String> = emptyList()
    val stored = mutableMapOf<String, GameSave>()
    override val saveRepository: SaveRepository = object : SaveRepository {
        override fun hasSlot(slotId: String) = slotId in stored
        override fun load(slotId: String): GameSave? = stored[slotId]
        override fun save(save: GameSave) { savedGames += save }
    }

    override fun openLevel(level: LevelDefinition) {
        openedLevels += level
    }

    override fun openFactoryMap() {
        openedFactoryMap = true
    }
}
