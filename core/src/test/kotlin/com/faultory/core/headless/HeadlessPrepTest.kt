package com.faultory.core.headless

import com.faultory.core.TestAssets
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.GameContent
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.PrepEndedEvent
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.save.ProductDeliveryStats
import com.faultory.core.shop.BeltNode
import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.PurchaseResult
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.WorkerAssignmentResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Prep and the two ways out of it, on the shipped levels. */
class HeadlessPrepTest {
    private val content = FileSystemContentSource(TestAssets.root).load()

    private fun HeadlessGame.prepEnds(): MutableList<GameEvent> {
        val published = mutableListOf<GameEvent>()
        eventBus.subscribe { if (it is PrepEndedEvent) published += it }
        return published
    }

    private fun HeadlessLevelSession.place(
        kind: PlacedShopObjectKind,
        catalogId: String,
        tile: TileCoordinate
    ): PlacedShopObject = assertIs<PurchaseResult.Success>(buyAndPlace(kind, catalogId, tile)).placedObject

    private fun HeadlessGame.counter(key: String): Long = encounterProgress.counters[key] ?: 0L

    /**
     * The shipped Servo Rush layout has no spot for the station yet, so add the pair of belts it
     * needs: a feeder from the left edge that ends at its input, and a belt leaving its output.
     */
    private fun withStationBelts(levelId: String): GameContent {
        val path = content.levelCatalog.levels.first { it.id == levelId }.shopAssetPath
        val blueprint = content.blueprintsByPath.getValue(path)
        val belts = listOf(
            ConveyorBelt("feeder", listOf(BeltNode(0f, 760f), BeltNode(400f, 760f))),
            ConveyorBelt("station-out", listOf(BeltNode(480f, 760f), BeltNode(1000f, 760f)))
        )
        return content.copy(
            blueprintsByPath = content.blueprintsByPath +
                (path to blueprint.copy(conveyorBelts = blueprint.conveyorBelts + belts))
        )
    }

    @Test
    fun `an untouched level never advances its clock`() {
        val game = HeadlessGame(content)
        val prepEnds = game.prepEnds()
        val session = game.openLevel("wheel-works")

        session.step(200f)

        assertFalse(session.isShiftStarted)
        assertFalse(session.isShiftEnded)
        assertEquals(0f, session.elapsedSeconds)
        assertTrue(prepEnds.isEmpty())
    }

    @Test
    fun `workers walk in prep and the first production starts the clock once`() {
        val game = HeadlessGame(content)
        val prepEnds = game.prepEnds()
        val session = game.openLevel("wheel-works")
        val machine = session.place(PlacedShopObjectKind.MACHINE, "wheel-press", TileCoordinate(10, 5))
        val worker = session.place(PlacedShopObjectKind.WORKER, "anywork-1", TileCoordinate(20, 5))
        assertIs<WorkerAssignmentResult.Success>(session.assignToMachine(worker.id, machine.id))
        val startTile = worker.position

        session.step(1f)

        assertNotEquals(startTile, session.placedObjects.first { it.id == worker.id }.position)
        assertFalse(session.isShiftStarted)
        assertEquals(0f, session.elapsedSeconds)

        session.step(30f)

        assertTrue(session.isShiftStarted)
        assertTrue(session.elapsedSeconds > 0f)
        assertEquals(1, prepEnds.size)
        assertEquals(1L, game.counter("prep.ended.__all__"))
        assertEquals(1L, game.counter("prep.ended.wheel-works.cause.production"))
    }

    @Test
    fun `the button starts servo-rush with only a servo station and supply then arrives`() {
        val saves = InMemorySaveRepository()
        saves.save(
            GameSave.forLevel("wheel-works", "wheel-works", emptyList(), emptyList()).copy(
                lastCompletedRun = CompletedRunStats(
                    completedAtEpochMillis = 0L,
                    goodProductsDelivered = 20,
                    faultyProductsDelivered = 0,
                    starsEarned = 3,
                    passed = true,
                    productDeliveryStats = listOf(ProductDeliveryStats("wheel", goodCount = 20))
                )
            )
        )
        val game = HeadlessGame(content = withStationBelts("servo-rush"), saveRepository = saves)
        val prepEnds = game.prepEnds()
        val session = game.openLevel("servo-rush")
        session.place(PlacedShopObjectKind.MACHINE, "servo-station", TileCoordinate(11, 19))

        session.step(60f)

        assertTrue(session.activeProducts.isEmpty(), "belt supply must not advance in prep")
        assertEquals(0f, session.elapsedSeconds)

        session.startShift()
        session.step(20f)

        assertTrue(session.activeProducts.isNotEmpty())
        assertEquals(1, prepEnds.size)
        assertEquals(1L, game.counter("prep.ended.servo-rush.cause.button"))
    }

    @Test
    fun `a sale pays in full in prep and half after the start, also across a reload`() {
        val saves = InMemorySaveRepository()
        val game = HeadlessGame(content, saveRepository = saves)
        val session = game.openLevel("wheel-works")
        val startingCash = session.cash
        val first = session.place(PlacedShopObjectKind.WORKER, "anywork-1", TileCoordinate(20, 5))
        val second = session.place(PlacedShopObjectKind.WORKER, "anywork-1", TileCoordinate(22, 5))
        val price = first.investedCash

        assertEquals(price, session.sell(first.id))
        session.startShift()
        session.step(30f)

        val reloaded = HeadlessGame(content, saveRepository = saves).openLevel("wheel-works")

        assertTrue(reloaded.isShiftStarted)
        assertEquals(price / 2, reloaded.sell(second.id))
        assertEquals(startingCash - price + price / 2, reloaded.cash)
    }

    @Test
    fun `runToShiftEnd ends with nothing built`() {
        val session = HeadlessGame(content).openLevel("wheel-works")

        session.runToShiftEnd()

        assertTrue(session.isShiftEnded)
    }
}
