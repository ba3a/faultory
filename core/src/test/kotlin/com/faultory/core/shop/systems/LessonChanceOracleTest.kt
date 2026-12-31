package com.faultory.core.shop.systems

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import com.faultory.core.TestAssets
import com.faultory.core.capture.CaptureRuntime
import com.faultory.core.capture.ScriptedChanceOracle
import com.faultory.core.config.CaptureSettings
import com.faultory.core.config.CaptureTier
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.LevelLesson
import com.faultory.core.content.MachineSlotType
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.ProductShippedEvent
import com.faultory.core.encounters.ProductionStartedEvent
import com.faultory.core.encounters.QaInspectionCompletedEvent
import com.faultory.core.encounters.SabotageCommittedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.headless.HeadlessGame
import com.faultory.core.headless.HeadlessLevelSession
import com.faultory.core.save.DayProgress
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.save.InMemoryTutorialProgressRepository
import com.faultory.core.save.SaveRepository
import com.faultory.core.save.TutorialProgress
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.shop.PurchaseResult
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.WorkerAssignmentResult
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LessonChanceOracleTest {
    private val content = FileSystemContentSource(TestAssets.root).load()
    private val never = chanceOracle { _, _ -> false }

    @Test
    fun `a first run of wheel-works teaches defects and QA on every seed`() {
        for (seed in 0L until SEEDS) {
            val game = HeadlessGame(content, seed = seed, boundedLuck = true)
            val events = game.record()
            val session = game.openLevel("wheel-works")
            session.buildLine("wheel-press")
            session.place(PlacedShopObjectKind.MACHINE, "camera-gate", nearShipping = true)

            session.runToShiftEnd()

            val faults = events.filterIsInstance<ProductionStartedEvent>().map { it.faultReason }
            assertTrue(events.none { it is SabotageCommittedEvent }, "seed $seed: sabotage")
            assertTrue(ProductFaultReason.PRODUCTION_DEFECT in faults.take(3), "seed $seed: $faults")
            assertTrue(faults.windowed(3).none { run -> run.all { it != null } }, "seed $seed: $faults")
            val firstFaulty = events.filterIsInstance<QaInspectionCompletedEvent>()
                .firstOrNull { it.actuallyFaulty }
            assertTrue(assertNotNull(firstFaulty, "seed $seed: nothing faulty inspected").classifiedAsFaulty)
        }
    }

    @Test
    fun `spring-shop is sabotaged at the first chance after the first delivery on every seed`() {
        for (seed in 0L until SEEDS) {
            val game = HeadlessGame(content, seed = seed, boundedLuck = true)
            val events = game.record()
            val session = game.openLevel("spring-shop")
            session.buildLine("spring-coiler")

            session.runToShiftEnd()

            val delivered = events.indexOfFirst { it is ProductShippedEvent }
            assertTrue(delivered >= 0, "seed $seed: nothing delivered")
            assertTrue(events.take(delivered).none { it is SabotageCommittedEvent }, "seed $seed: too early")
            val next = events.drop(delivered).filterIsInstance<ProductionStartedEvent>().first()
            assertEquals(ProductFaultReason.SABOTAGE, next.faultReason, "seed $seed")
        }
    }

    @Test
    fun `a reload in mid-shift forces no second event`() {
        for ((levelId, machineId) in listOf("spring-shop" to "spring-coiler", "wheel-works" to "wheel-press")) {
            val saves = InMemorySaveRepository()
            fun game() = HeadlessGame(content, saveRepository = saves, chanceOracle = never, boundedLuck = true)
            val first = game()
            val before = first.record()
            first.openLevel(levelId).apply {
                buildLine(machineId)
                startShift()
                step(30f)
            }
            assertEquals(1, before.faultsStarted(), "$levelId before the reload")

            val second = game()
            val after = second.record()
            second.openLevel(levelId).runToShiftEnd()

            assertTrue(after.any { it is ProductionStartedEvent }, "$levelId produced nothing after the reload")
            assertEquals(0, after.faultsStarted(), "$levelId after the reload")
        }
    }

    @Test
    fun `luck is bounded until the first pass, and again for a restarted level`() {
        fun faults(saves: SaveRepository, restarted: Set<String>): Int {
            val game = HeadlessGame(
                content,
                saveRepository = saves,
                chanceOracle = never,
                boundedLuck = true,
                tutorialProgressRepository = InMemoryTutorialProgressRepository(TutorialProgress(restarted))
            )
            val events = game.record()
            game.openLevel("wheel-works").apply {
                buildLine("wheel-press")
                runToShiftEnd()
            }
            return events.faultsStarted()
        }

        assertEquals(1, faults(InMemorySaveRepository(), emptySet()))
        assertEquals(0, faults(passedSaves(), emptySet()))
        assertEquals(1, faults(passedSaves(), setOf("wheel-works")))
    }

    @Test
    fun `passing a restarted level ends its bounded luck, failing does not`() {
        fun restartedAfterShift(delivered: Int, elapsedSeconds: Float = 89.9f): Set<String> {
            val save = wheelWorksSave().let {
                it.copy(
                    bestStars = 1,
                    activeShift = it.activeShift.copy(
                        day = DayProgress(
                            elapsedSeconds = elapsedSeconds,
                            deliveredGoodProducts = delivered,
                            hasStarted = true,
                            isCompletionReported = elapsedSeconds >= 90f
                        )
                    )
                )
            }
            val progress = InMemoryTutorialProgressRepository(TutorialProgress(setOf("wheel-works")))
            val game = HeadlessGame(
                content,
                saveRepository = InMemorySaveRepository(mapOf(save.slotId to save)),
                boundedLuck = true,
                tutorialProgressRepository = progress
            )
            game.openLevel("wheel-works").step(1f)
            return progress.load().restartedLessonLevelIds
        }

        assertEquals(setOf("wheel-works"), restartedAfterShift(delivered = 0))
        assertEquals(emptySet(), restartedAfterShift(delivered = 30))
        // A shift passed before the restart, opened again from its results.
        assertEquals(setOf("wheel-works"), restartedAfterShift(delivered = 30, elapsedSeconds = 90f))
    }

    @Test
    fun `headless runs have no bounded luck unless requested`() {
        val saves = InMemorySaveRepository()
        val game = HeadlessGame(content, saveRepository = saves, chanceOracle = never)
        val events = game.record()
        val session = game.openLevel("wheel-works")
        session.buildLine("wheel-press")

        session.runToShiftEnd()

        assertEquals(0, events.faultsStarted())
        assertNull(session.shopFloor.snapshot().lesson)
    }

    @Test
    fun `a capture cue beats the lesson and keeps its progress visible`() {
        val lesson = LevelLesson(noSabotage = true)
        val scripted = ScriptedChanceOracle(LessonChanceOracle(never, lesson, ShopFloorEvents()))

        scripted.cueNext(ChanceKind.SABOTAGE, true)

        assertTrue(scripted.roll(ChanceKind.SABOTAGE, 0f))
        assertFalse(scripted.roll(ChanceKind.SABOTAGE, 1f))
        assertNotNull(scripted.lessonSnapshot())
    }

    @Test
    fun `the capture runtime rolls through the oracle it is given`() = withGdxFiles {
        for (tier in listOf(CaptureTier.OFF, CaptureTier.DEVELOPER)) {
            val settings = CaptureSettings(
                requestedTier = tier,
                levelId = null,
                seed = 0L,
                presetName = "NORMAL",
                timelinePath = null,
                exportOnLaunch = false,
                outDir = null,
                fps = 60,
                borderless = false,
                saveRootOverride = null
            )
            val runtime = CaptureRuntime.forLevel("wheel-works", settings) {
                LessonChanceOracle(never, LevelLesson(defectByProduct = 1), ShopFloorEvents())
            }

            assertTrue(runtime.chanceOracle.roll(ChanceKind.PRODUCTION_DEFECT, 0f), "$tier")
        }
    }

    /** A developer-tier runtime resolves its frame directory through [Gdx.files]. */
    private fun withGdxFiles(block: () -> Unit) {
        val previous = Gdx.files
        val directory = Files.createTempDirectory("lesson-capture").toFile()
        Gdx.files = Proxy.newProxyInstance(
            com.badlogic.gdx.Files::class.java.classLoader,
            arrayOf(com.badlogic.gdx.Files::class.java)
        ) { _, _, _ -> FileHandle(directory) } as com.badlogic.gdx.Files
        try {
            block()
        } finally {
            Gdx.files = previous
            directory.deleteRecursively()
        }
    }

    private fun HeadlessGame.record(): MutableList<GameEvent> {
        val events = mutableListOf<GameEvent>()
        eventBus.subscribe { events += it }
        return events
    }

    private fun List<GameEvent>.faultsStarted(): Int = count { it is ProductionStartedEvent && it.faultReason != null }

    private fun wheelWorksSave() = GameSave.forLevel(
        slotId = "wheel-works",
        shopId = "wheel-works",
        unlockedWorkerIds = emptyList(),
        unlockedMachineIds = emptyList(),
        startingCash = 450
    )

    private fun passedSaves() = InMemorySaveRepository(mapOf("wheel-works" to wheelWorksSave().copy(bestStars = 1)))

    private fun HeadlessLevelSession.hire(workerId: String): PlacedShopObject.Worker =
        place(PlacedShopObjectKind.WORKER, workerId) as PlacedShopObject.Worker

    private fun HeadlessLevelSession.buildLine(machineId: String) {
        val machine = place(PlacedShopObjectKind.MACHINE, machineId)
        assertIs<WorkerAssignmentResult.Success>(assignToMachine(hire("anywork-1").id, machine.id))
    }

    /** On the first tile beside the belt that takes it: an inspector facing the belt, an operator off it. */
    private fun HeadlessLevelSession.place(
        kind: PlacedShopObjectKind,
        catalogId: String,
        nearShipping: Boolean = false
    ): PlacedShopObject {
        val grid = shopFloor.grid
        val workers = content.shopCatalog.workers.associateBy { it.id }
        val belt = grid.orderedBeltPaths.flatten()
        val tile = (if (nearShipping) belt.asReversed() else belt)
            .flatMap(grid::orthogonalNeighbors)
            .filter { it !in grid.beltTiles }
            .first { tile: TileCoordinate ->
                val placed = shopFloor.placementCandidates(kind, catalogId, tile, "probe", workers)
                    .firstOrNull(shopFloor::canPlaceObject)
                placed != null &&
                    shopFloor.slotPositionsFor(placed, MachineSlotType.OPERATOR)
                        .none { it.accessTile in grid.beltTiles } &&
                    shopFloor.slotPositionsFor(placed, MachineSlotType.QA).all { it.accessTile in grid.beltTiles }
            }
        return assertIs<PurchaseResult.Success>(buyAndPlace(kind, catalogId, tile)).placedObject
    }

    private companion object {
        const val SEEDS = 200L
    }
}
