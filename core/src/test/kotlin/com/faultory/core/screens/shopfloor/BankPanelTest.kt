package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.TestAssets
import com.faultory.core.config.GameConfig
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.content.MachineRecipe
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.ShopCatalog
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.content.WorkerRoleProfile
import com.faultory.core.content.counterItem
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.GameSave
import com.faultory.core.save.SaveRepository
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopFloorSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BankPanelTest {
    private val workerAlways = workerProfile("worker-a", Condition.Always)
    private val workerLocked = workerProfile("worker-b", Condition.LevelCompleted("level-1"))
    private val machineAlways = machineSpec("machine-a", Condition.Always)
    private val machineLocked = machineSpec("machine-b", Condition.LevelCompleted("level-1"))

    private val catalog = ShopCatalog(
        workers = listOf(workerAlways, workerLocked),
        machines = listOf(machineAlways, machineLocked),
        products = emptyList()
    )
    private val panel = BankPanel(CatalogLookup(catalog))

    @Test
    fun `rebuild includes all items when no prerequisites are required`() {
        val level = levelWith(workers = listOf("worker-a"), machines = listOf("machine-a"))
        panel.rebuild(level, ctx())
        val keys = panel.entries.map { it.key }
        assertEquals(1, keys.count { it.kind == PlacedShopObjectKind.WORKER })
        assertEquals(1, keys.count { it.kind == PlacedShopObjectKind.MACHINE })
    }

    @Test
    fun `rebuild excludes items whose unlock condition is not met`() {
        val level = levelWith(workers = listOf("worker-a", "worker-b"), machines = listOf("machine-a", "machine-b"))
        panel.rebuild(level, ctx())
        val keys = panel.entries.map { it.key }
        assertEquals(listOf("worker-a"), keys.filter { it.kind == PlacedShopObjectKind.WORKER }.map { it.catalogId })
        assertEquals(listOf("machine-a"), keys.filter { it.kind == PlacedShopObjectKind.MACHINE }.map { it.catalogId })
    }

    @Test
    fun `rebuild includes locked items when unlock condition is met`() {
        val level = levelWith(workers = listOf("worker-a", "worker-b"), machines = listOf("machine-a", "machine-b"))
        panel.rebuild(level, ctx(starsFor = mapOf("level-1" to 1)))
        assertEquals(4, panel.entries.size)
    }

    @Test
    fun `rebuild replaces previous entries`() {
        val level = levelWith(workers = listOf("worker-a"), machines = emptyList())
        panel.rebuild(level, ctx())
        assertEquals(1, panel.entries.size)

        panel.rebuild(levelWith(workers = emptyList(), machines = emptyList()), ctx())

        assertEquals(0, panel.entries.size)
    }

    @Test
    fun `toggleSelect selects unselected key`() {
        val level = levelWith(workers = listOf("worker-a"), machines = emptyList())
        panel.rebuild(level, ctx())
        val key = panel.entries.first().key
        panel.toggleSelect(key)
        assertEquals(key, panel.selectedKey)
    }

    @Test
    fun `toggleSelect deselects already-selected key`() {
        val level = levelWith(workers = listOf("worker-a"), machines = emptyList())
        panel.rebuild(level, ctx())
        val key = panel.entries.first().key
        panel.toggleSelect(key)
        panel.toggleSelect(key)
        assertNull(panel.selectedKey)
    }

    @Test
    fun `clearSelection removes the current selection`() {
        val level = levelWith(workers = listOf("worker-a"), machines = emptyList())
        panel.rebuild(level, ctx())
        val key = panel.entries.first().key
        panel.toggleSelect(key)
        panel.clearSelection()
        assertNull(panel.selectedKey)
    }

    @Test
    fun `4 worker and 8 machine cards lie fully in the bank and leave room for the auto-assign button`() {
        val workers = (1..4).map { workerProfile("worker-$it", Condition.Always) }
        val machines = (1..8).map { machineSpec("machine-$it", Condition.Always) }
        val fullPanel = BankPanel(CatalogLookup(ShopCatalog(workers, machines, emptyList())))
        fullPanel.rebuild(levelWith(workers = workers.map { it.id }, machines = machines.map { it.id }), ctx())

        fullPanel.layout()

        val bank = Rectangle(0f, 0f, GameConfig.virtualWidth, GameConfig.bankHeight)
        val cards = fullPanel.entries.map { it.bounds }
        assertEquals(12, cards.size)
        cards.forEach { assertTrue(bank.contains(it), "card $it leaves the bank") }
        cards.zipWithNext().forEach { (left, right) -> assertTrue(left.x + left.width < right.x, "$left $right") }
        val (workerCards, machineCards) = fullPanel.entries.partition { it.key.kind == PlacedShopObjectKind.WORKER }
        val button = assertNotNull(fullPanel.autoAssignBounds)
        assertTrue(bank.contains(button), "button $button leaves the bank")
        assertTrue(workerCards.maxOf { it.bounds.x + it.bounds.width } < button.x)
        assertTrue(button.x + button.width < machineCards.first().bounds.x)
    }

    @Test
    fun `without workers for sale the machine cards take their place, and there is no auto-assign button`() {
        fun laidOut(workers: List<String>) = BankPanel(CatalogLookup(catalog)).apply {
            rebuild(levelWith(workers, machines = listOf("machine-a")), ctx())
            layout()
        }
        val withWorkers = laidOut(workers = listOf("worker-a"))
        val button = assertNotNull(withWorkers.autoAssignBounds)
        val without = laidOut(workers = emptyList())

        assertEquals(withWorkers.entries.first().bounds.x, without.entries.single().bounds.x)
        assertNull(without.autoAssignBounds)
        val buttonX = button.x + button.width / 2f
        val buttonY = button.y + button.height / 2f
        withWorkers.updateHover(buttonX, buttonY, enabled = true)
        without.updateHover(buttonX, buttonY, enabled = true)
        assertTrue(withWorkers.isAutoAssignHovered)
        assertFalse(without.isAutoAssignHovered)
    }

    @Test
    fun `seven counter items get a section of their own and move no other card of any shipped level`() {
        val content = FileSystemContentSource(TestAssets.root).load()
        val shipped = content.shopCatalog
        val items = (1..7).map { counterItem("item-$it") }
        val bank = Rectangle(0f, 0f, GameConfig.virtualWidth, GameConfig.bankHeight)

        for (level in content.levelCatalog.levels) {
            val before = laidOut(shipped, level, content.conditionLibrary)
            val after = laidOut(shipped.copy(machines = shipped.machines + items), level, content.conditionLibrary)

            val (counterItems, others) = after.entries.partition { after.isCounterItem(it.key) }
            assertEquals(items.map { it.id }, counterItems.map { it.key.catalogId })
            assertEquals(before.entries, others, level.id)
            assertTrue(counterItems.all { after.isNew(it.key) && it.bounds.width >= 200f })
            val boxes = after.entries.map { it.bounds } + listOfNotNull(after.autoAssignBounds)
            boxes.forEach { assertTrue(bank.contains(it), "$it leaves the bank") }
            boxes.forEachIndexed { index, box ->
                boxes.drop(index + 1).forEach { assertFalse(box.overlaps(it), "${level.id}: $box $it") }
            }
        }
    }

    private fun laidOut(catalog: ShopCatalog, level: LevelDefinition, conditions: ConditionLibrary) =
        BankPanel(CatalogLookup(catalog)).apply {
            rebuild(level, ctx(conditions = conditions))
            layout()
        }

    @Test
    fun `a worker card costs the hire cost and a machine card the install cost`() {
        panel.rebuild(levelWith(workers = listOf("worker-a"), machines = listOf("machine-a")), ctx())

        val prices = panel.entries.associate { it.key.catalogId to priceWith(it, cash = 1_000).price }

        assertEquals(mapOf("worker-a" to 50, "machine-a" to 100), prices)
    }

    @Test
    fun `a card is affordable with cash equal to the price and not with one less`() {
        panel.rebuild(levelWith(workers = listOf("worker-a"), machines = listOf("machine-a")), ctx())

        for (entry in panel.entries) {
            val price = priceWith(entry, cash = 0).price
            assertTrue(priceWith(entry, cash = price).affordable, "${entry.key.catalogId} at $price")
            assertFalse(priceWith(entry, cash = price - 1).affordable, "${entry.key.catalogId} below $price")
        }
    }

    private fun priceWith(entry: BankEntry, cash: Int): BankCardPrice {
        val shopFloor = ShopFloor(
            blueprint = ShopBlueprint(
                id = "test-shop",
                shiftLengthSeconds = 60f,
                qualityThresholdPercent = 80f,
                conveyorBelts = emptyList()
            ),
            machineSpecsById = catalog.machines.associateBy { it.id },
            snapshot = ShopFloorSnapshot(cash = cash)
        )
        return bankCardPrice(entry, shopFloor, catalog.workers.associateBy { it.id })
    }

    private fun levelWith(workers: List<String>, machines: List<String>): LevelDefinition =
        LevelDefinition(
            id = "test-level",
            shopAssetPath = "shops/test.json",
            starThresholds = LevelStarThresholds(5, 10, 15),
            availableWorkerIds = workers,
            availableMachineIds = machines
        )

    private fun ctx(
        starsFor: Map<String, Int> = emptyMap(),
        conditions: ConditionLibrary = ConditionLibrary()
    ): EvaluationContext =
        EvaluationContext(
            saveRepository = BankPanelStubSaveRepository(starsFor),
            encounterProgress = EncounterProgress(),
            conditionLibrary = conditions
        )

    private fun workerProfile(id: String, unlockCondition: Condition): WorkerProfile =
        WorkerProfile(
            id = id,
            level = 1,
            hireCost = 50,
            walkSpeed = 200f,
            skin = "skin_$id",
            roleProfiles = listOf(
                WorkerRoleProfile(role = WorkerRole.PRODUCER_OPERATOR, taskDurationSeconds = 1f, defectChance = 0f)
            ),
            unlockCondition = unlockCondition
        )

    private fun machineSpec(id: String, unlockCondition: Condition): MachineSpec =
        MachineSpec(
            id = id,
            level = 1,
            type = MachineType.PRODUCER,
            manuality = Manuality.AUTOMATIC,
            skin = "skin_$id",
            installCost = 100,
            operationDurationSeconds = 1f,
            unlockCondition = unlockCondition,
            recipe = MachineRecipe(inputs = emptyList(), outputProductId = "product-a", durationSeconds = 1f, defectChance = 0f)
        )
}

private class BankPanelStubSaveRepository(private val starsFor: Map<String, Int>) : SaveRepository {
    override fun delete(slotId: String) = Unit
    override fun hasSlot(slotId: String): Boolean = starsFor.containsKey(slotId)
    override fun load(slotId: String): GameSave? {
        val stars = starsFor[slotId]?.takeIf { it > 0 } ?: return null
        return GameSave.forLevel(slotId = slotId, shopId = slotId, unlockedWorkerIds = emptyList(), unlockedMachineIds = emptyList())
            .copy(bestStars = stars)
    }
    override fun save(save: GameSave) {}
}
