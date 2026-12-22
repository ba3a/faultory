package com.faultory.core.screens.shopfloor

import com.faultory.core.TestAssets
import com.faultory.core.config.GameConfig
import com.faultory.core.config.UiMetrics
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.headless.HeadlessGame
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.PurchaseResult
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopFloorFactory
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.WorkerAssignmentResult
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A rendered frame's effect on a shipped level, in prep and in pause. */
class ShiftFrameDriverTest {
    private val content = FileSystemContentSource(TestAssets.root).load()
    private val level = content.levelCatalog.levels.first { it.id == "wheel-works" }
    private val blueprint = content.blueprintFor(level)
    private val workers = content.shopCatalog.workers.associateBy { it.id }
    private val save = GameSave.forLevel(level.id, blueprint.id, emptyList(), emptyList(), startingCash = 10_000)
    private val shopFloor = ShopFloorFactory.forLevel(
        level = level,
        shopCatalog = content.shopCatalog,
        blueprint = blueprint,
        save = save,
        saveRepository = InMemorySaveRepository(),
        conditionLibrary = content.conditionLibrary,
        random = Random(0)
    )
    private val controller = ShiftLifecycleController(
        host = HeadlessGame(content),
        level = level,
        nextLevel = null,
        shopFloor = shopFloor,
        workerProfilesById = workers,
        initialSave = save
    )
    private val blink = FailureBlinkController()
    private val driver = ShiftFrameDriver(controller, blink)

    private fun frames(seconds: Float) {
        repeat((seconds / GameConfig.simulationStepSeconds).toInt()) {
            driver.advance(GameConfig.simulationStepSeconds) {}
        }
    }

    private fun ShopFloor.place(
        kind: PlacedShopObjectKind,
        catalogId: String,
        tile: TileCoordinate
    ): PlacedShopObject =
        assertIs<PurchaseResult.Success>(purchaseAndPlace(kind, catalogId, tile, workers)).placedObject

    /** Buys a press and a worker and assigns one to the other, the commands the UI sends. */
    private fun staffPress(pressTile: TileCoordinate, workerTile: TileCoordinate): PlacedShopObject {
        val press = shopFloor.place(PlacedShopObjectKind.MACHINE, "wheel-press", pressTile)
        val worker = shopFloor.place(PlacedShopObjectKind.WORKER, "anywork-1", workerTile)
        assertIs<WorkerAssignmentResult.Success>(shopFloor.assignWorkerToMachine(worker.id, press.id, workers))
        return worker
    }

    private fun positionOf(worker: PlacedShopObject): TileCoordinate =
        shopFloor.placedObjects.first { it.id == worker.id }.position

    @Test
    fun `the failure blink ends during prep`() {
        blink.start("machine-1")

        driver.advance(UiMetrics.failureBlinkSeconds) {}

        assertNull(blink.machineId)
        assertEquals(0f, controller.dayDirector.elapsedSeconds)
    }

    @Test
    fun `the failure blink ends while paused`() {
        controller.togglePause()
        blink.start("machine-1")

        driver.advance(UiMetrics.failureBlinkSeconds) {}

        assertNull(blink.machineId)
        assertEquals(0f, controller.dayDirector.elapsedSeconds)
    }

    @Test
    fun `pause holds products, workers and the clock while building and assigning still work`() {
        staffPress(TileCoordinate(10, 5), TileCoordinate(20, 5))
        var framesLeft = 3_600
        while (shopFloor.activeProducts.isEmpty() && framesLeft-- > 0) {
            driver.advance(GameConfig.simulationStepSeconds) {}
        }
        assertTrue(shopFloor.activeProducts.isNotEmpty(), "a product must be on the floor before the pause")

        controller.togglePause()
        val late = staffPress(TileCoordinate(10, 17), TileCoordinate(20, 17))
        val lateStart = positionOf(late)
        val floorAtPause = shopFloor.snapshot()
        val clockAtPause = controller.dayDirector.elapsedSeconds

        frames(2f)

        assertEquals(floorAtPause, shopFloor.snapshot())
        assertEquals(lateStart, positionOf(late))
        assertEquals(clockAtPause, controller.dayDirector.elapsedSeconds)

        controller.togglePause()
        frames(2f)

        assertNotEquals(lateStart, positionOf(late))
        assertNotEquals(floorAtPause.products, shopFloor.snapshot().products)
        assertTrue(controller.dayDirector.elapsedSeconds > clockAtPause)
    }
}
