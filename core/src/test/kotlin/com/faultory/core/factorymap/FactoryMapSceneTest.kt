package com.faultory.core.factorymap

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.save.ProductDeliveryStats
import com.faultory.core.shop.CameraFraming
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class FactoryMapSceneTest {
    private val grounds = TileRect(0, 0, 60, 34)
    private val map = FactoryMap(
        grounds = grounds,
        camera = CameraFraming(grounds, grounds),
        seed = 7L,
        belts = listOf(
            MapBelt("supply", "maker", "user", listOf(TileCoordinate(0, 0), TileCoordinate(39, 0)))
        )
    )
    private val levels = listOf(level("maker"), level("user", listOf("maker")))

    @Test
    fun `an unplayed supplier's belt is empty and still`() {
        val scene = sceneOn(map, levels) { null }

        scene.update(3f)

        assertEquals(emptyList(), scene.cargo)
    }

    @Test
    fun `only a belt whose supplier delivered is running`() {
        val delivered = sceneOf(save(ProductDeliveryStats("wheel", goodCount = 5)))
        val nothing = sceneOf(save(ProductDeliveryStats("wheel")))

        assertTrue(delivered.isRunning("supply"))
        assertFalse(nothing.isRunning("supply"))
    }

    @Test
    fun `a held belt is still and empty until it is released`() {
        val scene = sceneOf(save(ProductDeliveryStats("wheel", goodCount = 5)))

        scene.holdBelts(setOf("supply"))
        scene.update(1f)

        assertFalse(scene.isRunning("supply"))
        assertEquals(emptyList(), scene.cargo)
        assertEquals(emptyList(), scene.movers)

        scene.holdBelts(emptySet())

        assertTrue(scene.isRunning("supply"))
        assertTrue(scene.cargo.isNotEmpty())
        assertEquals(scene.cargo.size, scene.movers.size)
    }

    @Test
    fun `a run that delivered nothing leaves the belt empty`() {
        val scene = sceneOf(save(ProductDeliveryStats("wheel")))

        scene.update(3f)

        assertEquals(emptyList(), scene.cargo)
    }

    @Test
    fun `a failed run that delivered still runs the belt`() {
        val scene = sceneOf(save(ProductDeliveryStats("wheel", goodCount = 5), passed = false))

        assertTrue(scene.cargo.isNotEmpty())
    }

    @Test
    fun `cargo carries the run's mix and faulty share`() {
        val scene = sceneOf(
            save(
                ProductDeliveryStats("wheel", goodCount = 10, productionDefectCount = 5),
                ProductDeliveryStats("spring", goodCount = 3, sabotageCount = 2)
            )
        )

        // Twenty delivered of a threshold of 20 fills the belt, and 40 tiles show the run twice.
        val shown = scene.cargo.groupingBy { it.productId to it.faultReason }.eachCount()

        assertEquals(
            mapOf(
                ("wheel" to null) to 20,
                ("wheel" to ProductFaultReason.PRODUCTION_DEFECT) to 10,
                ("spring" to null) to 6,
                ("spring" to ProductFaultReason.SABOTAGE) to 4
            ),
            shown
        )
    }

    @Test
    fun `density is deliveries over the three-star threshold, up to a full belt`() {
        assertEquals(10, sceneOf(save(ProductDeliveryStats("wheel", goodCount = 4, sabotageCount = 1))).cargo.size)
        assertEquals(40, sceneOf(save(ProductDeliveryStats("wheel", goodCount = 90))).cargo.size)
    }

    @Test
    fun `cargo moves from the supplier towards the consumer`() {
        val scene = sceneOf(save(ProductDeliveryStats("wheel", goodCount = 5)))
        val before = scene.cargo.map { it.x }.sorted()

        scene.update(0.1f)
        val after = scene.cargo.map { it.x }.sorted()

        assertTrue(after.first() > before.first())
        assertTrue(scene.cargo.all { it.heading == Orientation.EAST && it.y == 0.5f })
    }

    @Test
    fun `cargo rides at the map's belt speed, a tile and a half a second by default`() {
        // One item per 20 tiles, so the one that entered first stays the leading one.
        val delivered = save(ProductDeliveryStats("wheel", goodCount = 1))
        fun travelled(speed: Float?): Float {
            val authored = if (speed == null) map else map.copy(beltTilesPerSecond = speed)
            val scene = sceneOn(authored, levels, savesOf(delivered))
            val before = scene.cargo.maxOf { it.x }
            scene.update(2f)
            return scene.cargo.maxOf { it.x } - before
        }

        assertEquals(3f, travelled(null))
        assertEquals(8f, travelled(4f))
    }

    @Test
    fun `cargo follows the belt round a corner`() {
        val bent = map.copy(
            belts = listOf(
                map.belts.single().copy(
                    checkpoints = listOf(TileCoordinate(0, 0), TileCoordinate(3, 0), TileCoordinate(3, 3))
                )
            )
        )
        val scene = sceneOn(bent, levels, savesOf(save(ProductDeliveryStats("wheel", goodCount = 90))))

        repeat(100) {
            scene.update(0.07f)
            scene.cargo.forEach { assertTrue(it.y == 0.5f || it.x == 3.5f, "off the belt at ${it.x}, ${it.y}") }
        }
    }

    @Test
    fun `cargo on a one-tile belt moves towards the consumer and faces it`() {
        val supplier = MapBuilding("a", "maker", TileRect(1, 4, 3, 3), "s")
        val sides = mapOf(
            Orientation.EAST to TileRect(5, 4, 3, 3),
            Orientation.WEST to TileRect(1, 4, 3, 3),
            Orientation.NORTH to TileRect(4, 5, 3, 3),
            Orientation.SOUTH to TileRect(4, 1, 3, 3)
        )
        sides.forEach { (heading, area) ->
            val close = map.copy(
                buildings = listOf(supplier, MapBuilding("b", "user", area, "s")),
                belts = listOf(
                    map.belts.single().copy(checkpoints = listOf(TileCoordinate(4, 4), TileCoordinate(4, 4)))
                )
            )
            val scene = sceneOn(close, levels, savesOf(save(ProductDeliveryStats("wheel", goodCount = 90))))
            val before = scene.cargo.single().let { it.x to it.y }

            scene.update(0.1f)
            val item = scene.cargo.single()

            val step = heading.step()
            assertEquals(heading, item.heading)
            assertTrue((item.x - before.first) * step.x + (item.y - before.second) * step.y > 0f, "$heading")
            assertTrue(step.x != 0 || item.x == 4.5f)
            assertTrue(step.y != 0 || item.y == 4.5f)
        }
    }

    @Test
    fun `cargo on a one-tile belt without a consumer building still moves`() {
        val lone = map.copy(belts = listOf(map.belts.single().copy(checkpoints = List(2) { TileCoordinate(4, 4) })))
        val scene = sceneOn(lone, levels, savesOf(save(ProductDeliveryStats("wheel", goodCount = 90))))
        val before = scene.cargo.single().x

        scene.update(0.1f)

        assertTrue(scene.cargo.single().x > before)
    }

    @Test
    fun `cargo is listed far to near`() {
        val bent = map.copy(
            belts = listOf(
                map.belts.single().copy(checkpoints = listOf(TileCoordinate(0, 0), TileCoordinate(0, 9)))
            )
        )
        val scene = sceneOn(bent, levels, savesOf(save(ProductDeliveryStats("wheel", goodCount = 90))))

        assertEquals(scene.cargo.map { it.y }.sortedDescending(), scene.cargo.map { it.y })
    }

    @Test
    fun `the same seed and state give the same cargo, another seed another order`() {
        val state = save(
            ProductDeliveryStats("wheel", goodCount = 10),
            ProductDeliveryStats("spring", goodCount = 10)
        )
        fun cargoOf(seed: Long): List<String> {
            val scene = sceneOn(map.copy(seed = seed), levels, savesOf(state))
            repeat(30) { scene.update(0.05f) }
            return scene.cargo.map { "${it.productId} ${it.x}" }
        }

        assertEquals(cargoOf(7L), cargoOf(7L))
        assertNotEquals(cargoOf(7L), cargoOf(8L))
    }

    @Test
    fun `another visit gives another cargo order with the same mix`() {
        val state = save(
            ProductDeliveryStats("wheel", goodCount = 10),
            ProductDeliveryStats("spring", goodCount = 10)
        )
        val saves = InMemorySaveRepository(mapOf("maker" to state))
        fun cargoOf(visit: Long): List<String> {
            val scene = FactoryMapScene(
                map,
                levels,
                { EvaluationContext(saves, EncounterProgress(), ConditionLibrary()) },
                visitNumber = visit
            )
            return scene.cargo.sortedBy { it.x }.map { it.productId }
        }

        assertEquals(cargoOf(3L), cargoOf(3L))
        assertNotEquals(cargoOf(3L), cargoOf(4L))
        assertEquals(cargoOf(3L).sorted(), cargoOf(4L).sorted())
    }

    @Test
    fun `a belt without a supply link carries nothing`() {
        val unlinked = listOf(level("maker"), level("user"))
        val scene = sceneOn(map, unlinked, savesOf(save(ProductDeliveryStats("wheel", goodCount = 5))))

        assertEquals(emptyList(), scene.cargo)
    }

    private fun sceneOf(save: GameSave) = sceneOn(map, levels, savesOf(save))

    private fun sceneOn(
        map: FactoryMap,
        levels: List<LevelDefinition>,
        saveOf: (String) -> GameSave?
    ): FactoryMapScene {
        val played = levels.mapNotNull { level -> saveOf(level.id)?.let { level.id to it } }.toMap()
        val saves = InMemorySaveRepository(played)
        return FactoryMapScene(map, levels, { EvaluationContext(saves, EncounterProgress(), ConditionLibrary()) })
    }

    private fun savesOf(save: GameSave): (String) -> GameSave? = { id -> save.takeIf { id == "maker" } }

    private fun level(id: String, suppliers: List<String> = emptyList()) = LevelDefinition(
        id = id,
        shopAssetPath = "shops/$id.json",
        starThresholds = LevelStarThresholds(5, 10, 20),
        supplyingLevelIds = suppliers,
        availableWorkerIds = emptyList(),
        availableMachineIds = emptyList()
    )

    private fun save(vararg stats: ProductDeliveryStats, passed: Boolean = true) =
        GameSave.forLevel("maker", "shop", emptyList(), emptyList()).copy(
            lastCompletedRun = CompletedRunStats(
                completedAtEpochMillis = 1L,
                goodProductsDelivered = stats.sumOf { it.goodCount },
                faultyProductsDelivered = stats.sumOf { it.productionDefectCount + it.sabotageCount },
                starsEarned = 0,
                passed = passed,
                productDeliveryStats = stats.toList()
            )
        )
}
