package com.faultory.core.tutorial

import com.badlogic.gdx.files.FileHandle
import com.faultory.core.TestAssets
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.PurchaseOffer
import com.faultory.core.encounters.CashFlowReason
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.encounters.SabotageCommittedEvent
import com.faultory.core.headless.HeadlessGame
import com.faultory.core.headless.HeadlessLevelSession
import com.faultory.core.headless.HeadlessRunReport
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.save.InMemoryTutorialProgressRepository
import com.faultory.core.save.LocalTutorialProgressRepository
import com.faultory.core.save.TutorialProgress
import com.faultory.core.save.TutorialProgressRepository
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.shop.PurchaseResult
import com.faultory.core.shop.ShopProduct
import com.faultory.core.shop.ShopProductState
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.WorkerAssignmentResult
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HintEngineTest {
    private val content = FileSystemContentSource(TestAssets.root).load()
    private val catalog = shippedHints()

    private class FakeUi : HintUiState {
        override var selectedCard: PurchaseOffer? = null
        override var draggedWorkerId: String? = null
        override var pendingAssignmentWorkerId: String? = null
        override var menuObjectId: String? = null
        override var isPaused = false
        override var isModalOpen = false
        override var isQualityBelowThreshold = false
    }

    private inner class Level(
        levelId: String,
        val progress: TutorialProgressRepository = InMemoryTutorialProgressRepository(),
        isEnabled: Boolean = true,
        hints: HintCatalog = catalog
    ) {
        val game = HeadlessGame(content, saveRepository = savesBefore(levelId))
        val session: HeadlessLevelSession = game.openLevel(levelId)
        val ui = FakeUi()

        /** Attached on first use, so that what a test arranges before teaches the player nothing. */
        val engine by lazy {
            HintEngine(
                catalog = hints,
                world = HintWorld(
                    levelId = levelId,
                    shopFloor = session.shopFloor,
                    shopCatalog = content.shopCatalog,
                    offers = session.offers(),
                    evaluationContext = EvaluationContext(
                        saveRepository = game.saveRepository,
                        encounterProgress = game.encounterProgress,
                        conditionLibrary = content.conditionLibrary,
                        currentLevelId = levelId,
                        random = Random(0)
                    )
                ),
                ui = ui,
                progressRepository = progress,
                eventBus = game.eventBus,
                isEnabled = isEnabled
            )
        }

        val shown: String? get() = engine.activeHint?.hint?.id

        fun wait(seconds: Float) {
            repeat((seconds / TICK).toInt()) { engine.update(TICK) }
        }

        fun place(kind: PlacedShopObjectKind, catalogId: String, tile: TileCoordinate): PlacedShopObject =
            assertIs<PurchaseResult.Success>(session.buyAndPlace(kind, catalogId, tile)).placedObject

        fun machine(catalogId: String, x: Int, y: Int) =
            place(PlacedShopObjectKind.MACHINE, catalogId, TileCoordinate(x, y))

        fun worker(catalogId: String, x: Int, y: Int) =
            place(PlacedShopObjectKind.WORKER, catalogId, TileCoordinate(x, y))

        fun learned(): Set<HintSkill> = progress.load().learnedSkills
    }

    /** One star on every earlier level, as the items of a level can depend on them. */
    private fun savesBefore(levelId: String) = InMemorySaveRepository().apply {
        content.levelCatalog.levels.map { it.id }.takeWhile { it != levelId }.forEach { id ->
            save(GameSave.forLevel(id, id, emptyList(), emptyList(), startingCash = 0).copy(bestStars = 1))
        }
    }

    /** [signal] runs with the engine attached. */
    private class Scenario(
        val levelId: String,
        val signal: Level.() -> Unit = {},
        val arrange: Level.() -> Unit = {}
    )

    private val scenarios: Map<String, Scenario> = mapOf(
        "machines-make-products" to Scenario("wheel-works"),
        "place-on-free-tile" to Scenario("wheel-works") {
            ui.selectedCard = PurchaseOffer(PlacedShopObjectKind.MACHINE, "wheel-press")
        },
        "machine-needs-worker" to Scenario("wheel-works") { machine("wheel-press", 10, 5) },
        "drag-worker" to Scenario("wheel-works") { idleWorkerAndPress() },
        "worker-menu" to Scenario("wheel-works") { idleWorkerAndPress() },
        "faulty-product" to Scenario("wheel-works") {
            val tile = session.shopFloor.grid.beltTiles.first()
            session.shopFloor.state.addProduct(
                ShopProduct(
                    id = "faulty",
                    productId = "wheel",
                    sourceMachineId = "test",
                    faultReason = ProductFaultReason.PRODUCTION_DEFECT,
                    state = ShopProductState.ON_BELT,
                    tile = tile
                )
            )
        },
        "auto-assign" to Scenario("wheel-works") {
            worker("anywork-1", 10, 5)
            worker("anywork-1", 12, 5)
        },
        "quality-low" to Scenario("wheel-works") { ui.isQualityBelowThreshold = true },
        "cat-box" to Scenario("cat-visit") { catOnPress() },
        "hire-guard" to Scenario("spring-shop", signal = {
            game.eventBus.publish(SabotageCommittedEvent("m", "w", "p", "spring", "spring-shop"))
        }),
        "camera-guard" to Scenario("spring-shop") {
            machine("security-camera", 10, 10)
            worker("shop-guard", 20, 10)
        },
        "upgrade-unit" to Scenario("gear-hall") { worker("target-intern", 10, 5) },
        "servo-inputs" to Scenario("servo-rush") { machine("servo-station", 19, 10) },
        "robot-costume" to Scenario("agent-visit") { takenWorker() },
        "repair-machine" to Scenario("protest-day") { brokenMill() }
    )

    private fun Level.idleWorkerAndPress() {
        machine("wheel-press", 10, 5)
        worker("anywork-1", 20, 5)
    }

    /** Runs the shift until the first cat stops something. */
    private fun Level.catOnPress() {
        machine("wheel-press", 10, 10)
        session.startShift()
        while (session.shopFloor.sittingCatIds.isEmpty()) session.step(TICK)
    }

    /** Runs the shift until agents have taken the first of several workers. */
    private fun Level.takenWorker() {
        for (x in 22..28 step 2) worker("target-intern", x, 8)
        session.startShift()
        while (!session.shopFloor.isAnyoneAbsent) session.step(TICK)
    }

    private fun Level.brokenMill() {
        machine("gear-mill", 20, 9)
        session.startShift()
        while (session.placedObjects.none { it is PlacedShopObject.Machine && it.isBroken }) session.step(TICK)
    }

    /** Every other hint is silenced, so that priority does not decide the outcome. */
    private fun only(hintId: String, learned: Set<HintSkill> = emptySet()): Level {
        val required = listOfNotNull(catalog.hints.single { it.id == hintId }.requiredSkill)
        val progress = InMemoryTutorialProgressRepository(
            TutorialProgress(
                learnedSkills = learned + required,
                silencedHintIds = catalog.hints.map { it.id }.toSet() - hintId
            )
        )
        val scenario = scenarios.getValue(hintId)
        return Level(scenario.levelId, progress).apply {
            scenario.arrange(this)
            engine
            scenario.signal(this)
        }
    }

    @Test
    fun `each hint shows in its situation and level`() {
        assertEquals(catalog.hints.map { it.id }.toSet(), scenarios.keys)
        scenarios.keys.forEach { id ->
            val level = only(id)
            level.wait(9f)

            assertEquals(id, level.shown)
            assertTrue(level.engine.activeHint!!.marks.isNotEmpty(), id)
        }
    }

    @Test
    fun `the box hint points at the card, then at the free tiles, and stops for good with the first box`() {
        val level = only("cat-box")
        val boxCard = PurchaseOffer(PlacedShopObjectKind.MACHINE, "cardboard-box")
        level.wait(9f)
        assertEquals(listOf<HintMark>(HintMark.Card(boxCard)), level.engine.activeHint?.marks)

        level.ui.selectedCard = boxCard
        level.wait(9f)
        val tiles = level.engine.activeHint!!.marks.map { assertIs<HintMark.Tile>(it).tile }
        assertTrue(tiles.isNotEmpty() && tiles.none(level.session.shopFloor::isOccupied))

        val box = level.place(boxCard.kind, boxCard.catalogId, tiles.first())
        assertEquals(setOf(HintSkill.PLACE_BOX), level.learned() - HintSkill.PLACE_CARD)
        level.session.sell(box.id)
        level.wait(30f)
        assertTrue(level.session.shopFloor.sittingCatIds.isNotEmpty())
        assertNull(level.shown)
    }

    @Test
    fun `the box hint waits until a cat stops work`() {
        val level = Level("cat-visit", hints = HintCatalog(listOf(catalog.hints.single { it.id == "cat-box" })))
        level.machine("wheel-press", 10, 10)

        level.wait(30f)

        assertNull(level.shown)
    }

    @Test
    fun `the costume hint points at a worker, and the first costume ends it for good`() {
        val level = only("robot-costume")
        level.wait(9f)
        val worker = assertIs<HintMark.Placed>(level.engine.activeHint!!.marks.single())

        assertTrue(level.session.putOnCostume(worker.objectId, "robot-costume"))

        assertEquals(setOf(HintSkill.WEAR_COSTUME), level.learned())
        level.wait(30f)
        assertNull(level.shown)
    }

    @Test
    fun `a repair hint points at a broken machine while there is cash, and the first repair ends it for good`() {
        val hint = catalog.hints.single { it.id == "repair-machine" }
        val level = Level("protest-day", hints = HintCatalog(listOf(hint)))
        val press = level.machine("gear-mill", 20, 9)
        val floor = level.session.shopFloor
        level.wait(9f)
        assertNull(level.shown)

        floor.state.updateMachine(press.id) { it.isBroken = true }
        level.wait(9f)
        assertEquals(listOf<HintMark>(HintMark.Placed(press.id)), level.engine.activeHint?.marks)

        val cash = floor.cash
        floor.tryDeductCash(cash, CashFlowReason.PLACEMENT)
        level.wait(1f)
        assertNull(level.shown)

        floor.creditCash(cash, CashFlowReason.REFUND)
        assertTrue(level.session.repair(press.id))
        assertEquals(setOf(HintSkill.REPAIR_MACHINE), level.learned())
        level.wait(30f)
        assertNull(level.shown)
    }

    @Test
    fun `no hint shows after its skill is learned`() {
        catalog.hints.forEach { hint ->
            val level = only(hint.id, learned = setOf(hint.skill))
            level.wait(30f)

            assertNull(level.shown, hint.id)
        }
    }

    @Test
    fun `a player who makes progress every eight seconds never gets a hint`() {
        val level = Level("wheel-works")
        val actions: List<Level.() -> Unit> = listOf(
            { machine("wheel-press", 10, 5) },
            { worker("anywork-1", 20, 5) },
            { assign("anywork-1", "wheel-press") },
            { worker("anywork-1", 22, 5) },
            { session.sell(placed("camera-gate").id) },
            { session.sell(placed("wheel-press").id) }
        )
        level.machine("camera-gate", 4, 14)
        level.engine

        actions.forEach { action ->
            repeat((8f / TICK).toInt()) {
                level.engine.update(TICK)
                assertNull(level.shown)
            }
            level.action()
        }
    }

    @Test
    fun `progress removes the hint and restarts the wait, a rejected command does not`() {
        val level = Level("wheel-works")
        level.machine("camera-gate", 4, 14)
        level.worker("anywork-1", 20, 5)
        level.wait(5f)

        assertIs<WorkerAssignmentResult.Failure>(
            level.session.assignToMachine(level.placed("anywork-1").id, level.placed("camera-gate").id)
        )
        level.wait(4f)
        assertNotNull(level.shown)

        level.machine("wheel-press", 10, 5)
        assertNull(level.shown)
        level.wait(7f)
        assertNull(level.shown)
        level.wait(2f)
        assertEquals("drag-worker", level.shown)
    }

    @Test
    fun `an upgrade and a rotation are progress`() {
        // A hint that neither action can teach, so that it can return.
        val hint = catalog.hints.single { it.id == "quality-low" }.copy(levels = listOf("gear-hall"))
        val actions: List<Level.() -> Unit> = listOf(
            { upgrade("target-intern") },
            { assertTrue(session.rotate(placed("gear-mill").id, Orientation.EAST)) }
        )
        actions.forEach { action ->
            val level = Level("gear-hall", hints = HintCatalog(listOf(hint)))
            level.ui.isQualityBelowThreshold = true
            level.worker("target-intern", 10, 5)
            level.machine("gear-mill", 20, 11)
            level.wait(9f)
            assertEquals(hint.id, level.shown)

            level.action()
            assertNull(level.shown)
            level.wait(7f)
            assertNull(level.shown)
            level.wait(2f)
            assertEquals(hint.id, level.shown)
        }
    }

    @Test
    fun `taking the next step of the hinted action is progress`() {
        val level = Level("wheel-works")
        level.wait(9f)
        assertEquals("machines-make-products", level.shown)

        level.ui.selectedCard = PurchaseOffer(PlacedShopObjectKind.MACHINE, "wheel-press")
        level.wait(7f)
        assertNull(level.shown)
        level.wait(2f)
        assertEquals("place-on-free-tile", level.shown)
    }

    @Test
    fun `one hint is active, authored priority decides, and a silenced hint gives way`() {
        val level = Level("wheel-works")
        level.ui.isQualityBelowThreshold = true
        level.wait(9f)
        assertEquals("quality-low", level.shown)

        level.engine.silence("quality-low")
        level.wait(0.5f)

        assertEquals("machines-make-products", level.shown)
    }

    @Test
    fun `a hint goes away when its situation ends`() {
        val level = Level("wheel-works")
        level.ui.isQualityBelowThreshold = true
        level.engine.silence("machines-make-products")
        level.wait(9f)
        assertEquals("quality-low", level.shown)

        level.ui.isQualityBelowThreshold = false
        level.wait(0.5f)

        assertNull(level.shown)
    }

    @Test
    fun `steps are added every six seconds, and a drag hint starts at the pulse`() {
        val level = Level("wheel-works")
        level.wait(8.5f)
        assertEquals(HintStep.GLOW, level.engine.activeHint?.step)
        listOf(HintStep.PULSE, HintStep.GESTURE, HintStep.LINE, HintStep.LINE).forEach { step ->
            level.wait(6f)
            assertEquals(step, level.engine.activeHint?.step)
        }

        val drag = only("drag-worker")
        drag.wait(8.5f)
        assertEquals(HintStep.PULSE, drag.engine.activeHint?.step)
    }

    @Test
    fun `the wait and the steps take their lengths from the catalog`() {
        val level = Level("wheel-works", hints = catalog.copy(quietSeconds = 2f, stepSeconds = 1f))
        level.wait(1.5f)
        assertNull(level.shown)

        level.wait(1f)
        assertEquals(HintStep.GLOW, level.engine.activeHint?.step)
        level.wait(1f)
        assertEquals(HintStep.PULSE, level.engine.activeHint?.step)
    }

    @Test
    fun `a hint waits for the skill it requires`() {
        val hint = catalog.hints.single { it.id == "machines-make-products" }
        val level = Level("wheel-works", hints = HintCatalog(listOf(hint.copy(requiredSkill = HintSkill.ADD_QA))))
        level.wait(9f)
        assertNull(level.shown)

        level.machine("camera-gate", 4, 14)
        level.wait(9f)
        assertEquals(hint.id, level.shown)
    }

    @Test
    fun `timers stand still while paused or while a modal is open`() {
        val freezes: List<FakeUi.(Boolean) -> Unit> = listOf({ isPaused = it }, { isModalOpen = it })
        freezes.forEach { freeze ->
            val level = Level("wheel-works")
            level.wait(5f)
            level.ui.freeze(true)
            level.wait(30f)
            assertNull(level.shown)

            level.ui.freeze(false)
            level.wait(4f)
            level.ui.freeze(true)
            level.wait(30f)

            assertEquals(HintStep.GLOW, level.engine.activeHint?.step)
        }
    }

    @Test
    fun `what the player does is learned, with or without a hint`() {
        val level = Level("wheel-works")
        level.engine

        level.machine("wheel-press", 10, 5)
        level.worker("anywork-1", 20, 5)
        level.machine("camera-gate", 4, 14)

        assertEquals(
            setOf(HintSkill.PLACE_CARD, HintSkill.PLACE_PRODUCER, HintSkill.HIRE_WORKER, HintSkill.ADD_QA),
            level.learned()
        )
    }

    @Test
    fun `hiring a guard and staffing a camera are learned`() {
        val level = Level("spring-shop")
        level.machine("security-camera", 10, 10)
        level.engine

        level.worker("shop-guard", 20, 10)
        assertTrue(HintSkill.HIRE_GUARD in level.learned())
        assertTrue(HintSkill.STAFF_CAMERA !in level.learned())

        level.assign("shop-guard", "security-camera")
        assertTrue(HintSkill.STAFF_CAMERA in level.learned())
    }

    @Test
    fun `an upgrade is learned`() {
        val level = Level("gear-hall")
        level.worker("target-intern", 10, 5)
        level.engine

        level.upgrade("target-intern")

        assertEquals(setOf(HintSkill.UPGRADE_UNIT), level.learned())
    }

    @Test
    fun `posting a worker to quality control is learned as adding QA`() {
        val level = Level("wheel-works")
        level.worker("anywork-1", 20, 5)
        level.engine

        assertIs<WorkerAssignmentResult.Success>(level.session.assignToQa(level.placed("anywork-1").id))

        assertTrue(HintSkill.ADD_QA in level.learned())
    }

    @Test
    fun `an assignment by drag opens the way to the worker menu hint`() {
        val level = Level("wheel-works")
        level.idleWorkerAndPress()
        level.engine
        level.ui.draggedWorkerId = level.placed("anywork-1").id

        level.assign("anywork-1", "wheel-press")

        assertEquals(setOf(HintSkill.ASSIGN_WORKER, HintSkill.ASSIGN_BY_DRAG), level.learned())
    }

    @Test
    fun `auto-assign is not learning to assign`() {
        val level = Level("wheel-works")
        level.idleWorkerAndPress()
        level.engine

        level.session.autoAssign()

        assertEquals(setOf(HintSkill.USE_AUTO_ASSIGN), level.learned())
    }

    @Test
    fun `opening the worker menu is learned`() {
        val level = Level("wheel-works")
        level.worker("anywork-1", 20, 5)
        level.ui.menuObjectId = level.placed("anywork-1").id

        level.wait(TICK)

        assertEquals(setOf(HintSkill.OPEN_WORKER_MENU), level.learned())
    }

    @Test
    fun `feeding a servo is learned only where servos can be built`() {
        listOf(Triple("gear-hall", 20, false), Triple("servo-rush", 12, true)).forEach { (levelId, x, teaches) ->
            val level = Level(levelId)
            level.machine("gear-mill", x, 11)
            level.engine

            level.session.startShift()
            level.session.step(5f)

            assertEquals(teaches, HintSkill.FEED_SERVO in level.learned(), levelId)
        }
    }

    @Test
    fun `with hints off nothing shows but skills are still learned`() {
        val level = Level("wheel-works", isEnabled = false)
        level.wait(30f)
        assertNull(level.shown)

        level.machine("wheel-press", 10, 5)

        assertTrue(HintSkill.PLACE_PRODUCER in level.learned())
    }

    @Test
    fun `the hint switch and a tutorial replay reach a running level`() {
        val level = Level("wheel-works")
        level.wait(30f)
        assertNotNull(level.shown)

        level.engine.settingsChanged(isEnabled = false)
        level.wait(30f)
        assertNull(level.shown)

        level.machine("wheel-press", 10, 5)
        level.progress.save(TutorialProgress())
        level.engine.settingsChanged(isEnabled = true)
        level.worker("anywork-1", 10, 7)

        assertFalse(HintSkill.PLACE_PRODUCER in level.learned())
    }

    @Test
    fun `a detached engine hears no more events`() {
        val level = Level("wheel-works")
        level.engine.detach()

        level.machine("wheel-press", 10, 5)

        assertEquals(emptySet(), level.learned())
    }

    @Test
    fun `a silenced hint and a learned skill survive a restart`() {
        val directory = Files.createTempDirectory("tutorial").toFile()
        try {
            val file = directory.resolve("tutorial.json")
            fun repository() = LocalTutorialProgressRepository(handleFactory = { FileHandle(file) })
            val first = Level("wheel-works", repository())
            first.engine.silence("machines-make-products")
            first.ui.isQualityBelowThreshold = true
            first.machine("camera-gate", 4, 14)
            first.engine.detach()

            val second = Level("wheel-works", repository())
            second.ui.isQualityBelowThreshold = true
            second.wait(30f)

            assertNull(second.shown)
            assertEquals(setOf("machines-make-products"), repository().load().silencedHintIds)
            assertTrue(HintSkill.ADD_QA in repository().load().learnedSkills)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `the engine does not change what the simulation does`() {
        listOf("wheel-works", "cat-visit", "spring-shop", "gear-hall", "servo-rush").forEach { levelId ->
            val without = run(levelId, attached = false)
            val with = run(levelId, attached = true)

            assertEquals(without.first, with.first, levelId)
            assertContentEquals(without.second, with.second, levelId)
        }
    }

    private fun run(levelId: String, attached: Boolean): Pair<HeadlessRunReport, List<String>> {
        val level = Level(levelId)
        val machineId = content.levelCatalog.levels.single { it.id == levelId }.availableMachineIds.first()
        val placed = (8..30).firstNotNullOf { x ->
            level.session.buyAndPlace(PlacedShopObjectKind.MACHINE, machineId, TileCoordinate(x, 11))
                as? PurchaseResult.Success
        }
        assertEquals(machineId, placed.placedObject.catalogId)
        repeat(2) {
            level.session.buyAndPlace(PlacedShopObjectKind.WORKER, "anywork-1", TileCoordinate(20 + it, 6))
        }
        if (attached) level.engine
        level.session.startShift()
        var seconds = 0f
        while (!level.session.isShiftEnded) {
            level.session.step(TICK)
            if (attached) level.engine.update(TICK)
            seconds += TICK
            if (seconds == 20f) level.session.autoAssign()
        }
        val floor = level.session.placedObjects + level.session.activeProducts
        return level.session.report() to floor.map { it.toString() }
    }

    private fun Level.placed(catalogId: String): PlacedShopObject =
        session.placedObjects.first { it.catalogId == catalogId }

    private fun Level.upgrade(catalogId: String) {
        val id = placed(catalogId).id
        assertTrue(session.upgrade(id, session.upgradeOptions(id).first().targetCatalogId))
    }

    private fun Level.assign(workerCatalogId: String, machineCatalogId: String) {
        assertIs<WorkerAssignmentResult.Success>(
            session.assignToMachine(placed(workerCatalogId).id, placed(machineCatalogId).id)
        )
    }

    private companion object {
        /** Exact in binary, so that sums of ticks are exact. */
        const val TICK = 0.25f
    }
}
