package com.faultory.balance

import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.headless.HeadlessGame
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemoryEncounterProgressRepository
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.shop.AssignmentTarget
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.PurchaseResult
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.TileCoordinate
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PlanPlayerTest {

    private val content by lazy { FileSystemContentSource(TestAssets.root).load() }
    private val levelId get() = content.levelCatalog.levels.first().id

    private fun session(seed: Long = 1L) = HeadlessGame(
        content = content,
        seed = seed,
        saveRepository = InMemorySaveRepository(),
        encounterProgressRepository = InMemoryEncounterProgressRepository()
    ).openLevel(levelId)

    @Test
    fun `failures are recorded as data not exceptions`() {
        val plan = Plan(
            forLevel = levelId,
            steps = listOf(
                PlanStep(at = 0f, `do` = PlanCommand.BUY, objectKind = "MACHINE",
                    catalogId = "nonexistent-id", tile = listOf(5, 5))
            )
        )
        val player = PlanPlayer(plan)
        val s = session()
        player.act(s)
        assertEquals(1, player.failures.size)
        assertTrue(player.failures[0].reason.isNotEmpty())
    }

    @Test
    fun `AUTO_ASSIGN sends an idle worker to the only machine`() {
        val level = content.levelCatalog.levels.first()
        val plan = Plan(
            forLevel = level.id,
            steps = listOf(PlanStep(at = 0f, `do` = PlanCommand.AUTO_ASSIGN))
        )
        val s = session()
        val machine = level.availableMachineIds.first { id ->
            content.shopCatalog.machines.first { it.id == id }.requiresOperator()
        }
        val grid = s.shopFloor.grid
        fun buyAnywhere(kind: PlacedShopObjectKind, catalogId: String): PurchaseResult.Success =
            grid.floor.xRange.asSequence()
                .flatMap { x -> grid.floor.yRange.asSequence().map { y -> TileCoordinate(x, y) } }
                .map { s.buyAndPlace(kind, catalogId, it) }
                .filterIsInstance<PurchaseResult.Success>()
                .first()
        val press = buyAnywhere(PlacedShopObjectKind.MACHINE, machine).placedObject
        val worker = buyAnywhere(PlacedShopObjectKind.WORKER, level.availableWorkerIds.first()).placedObject

        PlanPlayer(plan).act(s)

        val assigned = s.placedObjects.first { it.id == worker.id } as PlacedShopObject.Worker
        assertEquals(press.id, assigned.assignedMachineId)
    }

    @Test
    fun `steps at zero fire on first act`() {
        val plan = Plan(
            forLevel = levelId,
            steps = listOf(
                PlanStep(at = 0f, `do` = PlanCommand.BUY, objectKind = "MACHINE",
                    catalogId = "nonexistent", tile = listOf(5, 5))
            )
        )
        val player = PlanPlayer(plan)
        val s = session()
        player.act(s)
        assertEquals(1, player.failures.size, "Step at=0 should fire on first act")
    }

    @Test
    fun `steps fire only once`() {
        val plan = Plan(
            forLevel = levelId,
            steps = listOf(
                PlanStep(at = 0f, `do` = PlanCommand.BUY, objectKind = "MACHINE",
                    catalogId = "nonexistent", tile = listOf(5, 5))
            )
        )
        val player = PlanPlayer(plan)
        val s = session()
        player.act(s)
        player.act(s)  // act again at same time — step should not fire again
        assertEquals(1, player.failures.size, "Step must only fire once")
    }

    @Test
    fun `ASSIGN_QA rejects a tile without x and y`() {
        val plan = Plan(
            forLevel = levelId,
            steps = listOf(
                PlanStep(at = 0f, `do` = PlanCommand.ASSIGN_QA, worker = "nobody", tile = listOf(1))
            )
        )
        val player = PlanPlayer(plan)

        player.act(session())

        assertEquals("assignQa: tile must have [x, y]", player.failures.single().reason)
    }

    @Test
    fun `ASSIGN_QA passes its tile on as the post`() {
        val s = session()
        val bought = s.buyAndPlace(PlacedShopObjectKind.WORKER, "anywork-1", TileCoordinate(20, 5))
        val worker = assertIs<PurchaseResult.Success>(bought).placedObject
        val workersById = content.shopCatalog.workers.associateBy { it.id }
        val farthest = s.shopFloor.assignmentTargetsFor(worker.id, workersById)
            .filterIsInstance<AssignmentTarget.QaPost>()
            .map { it.tile }
            .maxBy { abs(it.x - worker.position.x) + abs(it.y - worker.position.y) }
        val step = PlanStep(at = 0f, `do` = PlanCommand.ASSIGN_QA, worker = worker.id,
            tile = listOf(farthest.x, farthest.y))
        val player = PlanPlayer(Plan(forLevel = levelId, steps = listOf(step)))

        player.act(s)

        assertEquals(emptyList(), player.failures)
        val posted = assertIs<PlacedShopObject.Worker>(s.placedObjects.single { it.id == worker.id })
        assertEquals(farthest, posted.qaPostTile)
    }

    @Test
    fun `a costume goes on and off by plan`() {
        val saves = InMemorySaveRepository().apply {
            save(
                GameSave.forLevel("safety-audit", "safety-audit", emptyList(), emptyList(), startingCash = 0)
                    .copy(bestStars = 1)
            )
        }
        val s = HeadlessGame(content = content, seed = 1L, saveRepository = saves).openLevel(levelId)
        val steps = listOf(
            PlanStep(at = 0f, `do` = PlanCommand.BUY, objectKind = "WORKER", catalogId = "anywork-1",
                tile = listOf(20, 5), `as` = "robot"),
            PlanStep(at = 0f, `do` = PlanCommand.PUT_ON_COSTUME, `object` = "robot", catalogId = "robot-costume")
        )
        val player = PlanPlayer(Plan(forLevel = levelId, steps = steps))
        player.act(s)
        assertEquals(emptyList(), player.failures)
        val worker = s.placedObjects.filterIsInstance<PlacedShopObject.Worker>().single()
        assertEquals("robot-costume", worker.costumeId)

        val off = PlanStep(at = 0f, `do` = PlanCommand.TAKE_OFF_COSTUME, `object` = worker.id)
        val undress = PlanPlayer(Plan(forLevel = levelId, steps = listOf(off, off)))
        undress.act(s)
        assertEquals("takeOffCostume ${worker.id}: wears no costume", undress.failures.single().reason)
    }

    @Test
    fun `REPAIR repairs a broken machine once`() {
        val press = PlacedShopObject.Machine("press", "wheel-press", TileCoordinate(10, 5), isBroken = true)
        val fresh = GameSave.forLevel(levelId, levelId, emptyList(), emptyList())
        val floor = ShopFloorSnapshot(placements = listOf(press), cash = 100)
        val saves = InMemorySaveRepository().apply {
            save(fresh.copy(activeShift = fresh.activeShift.copy(floor = floor)))
        }
        val s = HeadlessGame(content = content, seed = 1L, saveRepository = saves).openLevel(levelId)
        val repair = PlanStep(at = 0f, `do` = PlanCommand.REPAIR, `object` = "press")
        val player = PlanPlayer(Plan(forLevel = levelId, steps = listOf(repair, repair)))

        player.act(s)

        assertEquals(82, s.cash)
        assertEquals("repair press: not a broken machine that waits for a repair", player.failures.single().reason)
        repeat(60) { s.step(0.1f) }
        assertEquals(press.copy(isBroken = false), s.placedObjects.single())
    }

    @Test
    fun `START_SHIFT ends prep`() {
        val plan = Plan(forLevel = levelId, steps = listOf(PlanStep(at = 0f, `do` = PlanCommand.START_SHIFT)))
        val s = session()

        PlanPlayer(plan).act(s)

        assertTrue(s.isShiftStarted)
    }

    @Test
    fun `SELL gives a bought unit back`() {
        val s = session()
        val cash = s.cash
        val plan = Plan(
            forLevel = levelId,
            steps = listOf(
                PlanStep(at = 0f, `do` = PlanCommand.BUY, objectKind = "WORKER",
                    catalogId = "anywork-1", tile = listOf(20, 5), `as` = "w1"),
                PlanStep(at = 0f, `do` = PlanCommand.SELL, `object` = "w1")
            )
        )
        val player = PlanPlayer(plan)

        player.act(s)

        assertEquals(emptyList(), player.failures)
        assertEquals(cash, s.cash)
        assertTrue(s.placedObjects.isEmpty())
    }

    @Test
    fun `steps with future at do not fire at t=0`() {
        val plan = Plan(
            forLevel = levelId,
            steps = listOf(
                PlanStep(at = 60f, `do` = PlanCommand.BUY, objectKind = "MACHINE",
                    catalogId = "nonexistent", tile = listOf(5, 5))
            )
        )
        val player = PlanPlayer(plan)
        val s = session()
        player.act(s)
        assertEquals(0, player.failures.size, "Step at=60 must not fire at t=0")
    }

    @Test
    fun `CONTINUE mode keeps processing after a failure`() {
        val plan = Plan(
            forLevel = levelId,
            onFailure = OnFailure.CONTINUE,
            steps = listOf(
                PlanStep(at = 0f, `do` = PlanCommand.BUY, objectKind = "MACHINE",
                    catalogId = "nonexistent-1", tile = listOf(5, 5), `as` = "bad1"),
                PlanStep(at = 0f, `do` = PlanCommand.BUY, objectKind = "MACHINE",
                    catalogId = "nonexistent-2", tile = listOf(6, 6), `as` = "bad2")
            )
        )
        val player = PlanPlayer(plan)
        val s = session()
        player.act(s)
        assertEquals(2, player.failures.size, "Both steps should be attempted in CONTINUE mode")
    }

    @Test
    fun `ABORT mode stops after first failure`() {
        val plan = Plan(
            forLevel = levelId,
            onFailure = OnFailure.ABORT,
            steps = listOf(
                PlanStep(at = 0f, `do` = PlanCommand.BUY, objectKind = "MACHINE",
                    catalogId = "nonexistent-1", tile = listOf(5, 5), `as` = "bad1"),
                PlanStep(at = 0f, `do` = PlanCommand.BUY, objectKind = "MACHINE",
                    catalogId = "nonexistent-2", tile = listOf(6, 6), `as` = "bad2")
            )
        )
        val player = PlanPlayer(plan)
        val s = session()
        player.act(s)
        assertEquals(1, player.failures.size, "Only the first failure recorded in ABORT mode")
    }

    @Test
    fun `SKIP_DEPENDENTS skips steps that use a failed label`() {
        val plan = Plan(
            forLevel = levelId,
            onFailure = OnFailure.SKIP_DEPENDENTS,
            steps = listOf(
                // First step: will fail, label 'w1' goes into failedLabels
                PlanStep(at = 0f, `do` = PlanCommand.BUY, objectKind = "WORKER",
                    catalogId = "nonexistent-worker", tile = listOf(5, 5), `as` = "w1"),
                // Second step: uses 'w1' (in worker field) — should be skipped
                PlanStep(at = 0f, `do` = PlanCommand.ASSIGN, worker = "w1", machine = "m1")
            )
        )
        val player = PlanPlayer(plan)
        val s = session()
        player.act(s)
        // Only 1 failure (the buy); assign was skipped because w1 was a failed label
        assertEquals(1, player.failures.size, "assign step should be skipped, not add a second failure")
    }

    @Test
    fun `multiple failures reported for multiple steps in CONTINUE mode`() {
        val plan = Plan(
            forLevel = levelId,
            onFailure = OnFailure.CONTINUE,
            steps = (1..3).map { i ->
                PlanStep(at = 0f, `do` = PlanCommand.BUY, objectKind = "MACHINE",
                    catalogId = "bad-$i", tile = listOf(i, 5))
            }
        )
        val player = PlanPlayer(plan)
        val s = session()
        player.act(s)
        assertEquals(3, player.failures.size)
    }
}
