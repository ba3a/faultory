package com.faultory.core.screens.shopfloor

import com.faultory.core.content.BinaryUpgradeTree
import com.faultory.core.content.CostumeDefinition
import com.faultory.core.content.FaultyProductStrategy
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.content.MachineRecipe
import com.faultory.core.content.MachineShapeTile
import com.faultory.core.content.MachineSlotSpec
import com.faultory.core.content.MachineSlotType
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.ShopCatalog
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.content.WorkerRoleProfile
import com.faultory.core.i18n.useShippedTexts
import com.faultory.core.save.InMemoryTutorialProgressRepository
import com.faultory.core.save.GameSave
import com.faultory.core.save.SaveRepository
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.TileCoordinate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkerAssignmentControllerTest {
    @BeforeTest
    fun setUp() = useShippedTexts()

    private val workerNoQa = WorkerProfile(
        id = "worker-simple",
        level = 1,
        hireCost = 50,
        walkSpeed = 200f,
        skin = "s",
        roleProfiles = listOf(WorkerRoleProfile(WorkerRole.PRODUCER_OPERATOR, 1f, defectChance = 0f))
    )
    private val workerWithQa = WorkerProfile(
        id = "worker-qa",
        level = 1,
        hireCost = 60,
        walkSpeed = 200f,
        skin = "s",
        roleProfiles = listOf(
            WorkerRoleProfile(WorkerRole.PRODUCER_OPERATOR, 1f, defectChance = 0f),
            WorkerRoleProfile(
                role = WorkerRole.QA,
                taskDurationSeconds = 1.4f,
                inspectionDurationSeconds = 1.4f,
                detectionAccuracy = 0.84f,
                faultyProductStrategy = FaultyProductStrategy.HAND_TO_PRODUCER,
                acceptedProductIds = listOf("p")
            )
        )
    )
    private val machineSpec = MachineSpec(
        id = "press",
        level = 1,
        type = MachineType.PRODUCER,
        manuality = Manuality.HUMAN_OPERATED,
        skin = "s",
        installCost = 100,
        operationDurationSeconds = 1f,
        shape = listOf(MachineShapeTile(0, 0)),
        slots = listOf(MachineSlotSpec(0, 0, Orientation.NORTH, MachineSlotType.OPERATOR)),
        minimumOperatorWorkerIds = listOf("worker-simple"),
        recipe = MachineRecipe(inputs = emptyList(), outputProductId = "p", durationSeconds = 1f, defectChance = 0f)
    )
    private val blueprint = ShopBlueprint(
        id = "shop", qualityThresholdPercent = 90f,
        shiftLengthSeconds = 60f, conveyorBelts = emptyList()
    )
    private val level = LevelDefinition(
        id = "lvl", shopAssetPath = "s.json",
        starThresholds = LevelStarThresholds(5, 10, 15),
        availableWorkerIds = emptyList(), availableMachineIds = emptyList()
    )

    private fun shopFloor(
        vararg objects: PlacedShopObject,
        cash: Int = 0,
        costumes: List<CostumeDefinition> = emptyList()
    ): ShopFloor = ShopFloor(
        blueprint = blueprint,
        machineSpecsById = mapOf(machineSpec.id to machineSpec),
        snapshot = ShopFloorSnapshot(placements = objects.toList(), cash = cash),
        costumesById = costumes.associateBy { it.id }
    )

    private fun controller(
        shopFloor: ShopFloor,
        vararg workers: WorkerProfile = arrayOf(workerNoQa, workerWithQa),
        onLifecycle: (ShiftLifecycleController) -> Unit = {}
    ): WorkerAssignmentController {
        val catalog = CatalogLookup(ShopCatalog(workers = workers.toList(), machines = listOf(machineSpec), products = emptyList()))
        val bankPanel = BankPanel(catalog)
        val lifecycle = ShiftLifecycleController(
            host = object : ShiftLifecycleHost {
                override val tutorialProgressRepository = InMemoryTutorialProgressRepository()
                override val levelIds: List<String> = emptyList()
                override val saveRepository: SaveRepository = object : SaveRepository {
                    override fun delete(slotId: String) = Unit
                    override fun hasSlot(slotId: String) = false
                    override fun load(slotId: String): GameSave? = null
                    override fun save(save: GameSave) {}
                }
                override fun openLevel(level: LevelDefinition) {}
                override fun openFactoryMap() {}
            },
            level = level,
            nextLevel = null,
            shopFloor = shopFloor,
            workerProfilesById = workers.associateBy { it.id },
            initialSave = GameSave.forLevel("s", "shop", emptyList(), emptyList())
        )
        onLifecycle(lifecycle)
        val upgradeFlow = UpgradeFlowController(shopFloor, catalog, lifecycle)
        val assignments = AssignmentCommands(shopFloor, catalog, FailureBlinkController(), lifecycle)
        return WorkerAssignmentController(shopFloor, catalog, bankPanel, assignments, lifecycle, upgradeFlow)
    }

    @Test
    fun `openContextMenuForWorker does nothing when worker id does not exist`() {
        val floor = shopFloor()
        val ctrl = controller(floor)

        ctrl.openContextMenuForWorker("nonexistent", 100f, 100f)

        assertNull(ctrl.contextMenu)
    }

    @Test
    fun `openContextMenuForWorker builds menu with ASSIGN_TO_MACHINE for basic worker`() {
        val floor = shopFloor(workerObject("worker-simple", TileCoordinate(3, 3)))
        val ctrl = controller(floor, workerNoQa)

        ctrl.openContextMenuForWorker("worker-1", 100f, 100f)

        val menu = assertNotNull(ctrl.contextMenu)
        assertEquals(
            listOf(ObjectContextAction.ASSIGN_TO_MACHINE, ObjectContextAction.SELL),
            menu.options.map { it.action }
        )
    }

    @Test
    fun `openContextMenuForWorker adds ASSIGN_TO_QA action for worker with full qa profile`() {
        val floor = shopFloor(workerObject("worker-qa", TileCoordinate(3, 3)))
        val ctrl = controller(floor, workerWithQa)

        ctrl.openContextMenuForWorker("worker-1", 100f, 100f)

        val menu = assertNotNull(ctrl.contextMenu)
        val actions = menu.options.map { it.action }
        assertTrue(ObjectContextAction.ASSIGN_TO_MACHINE in actions)
        assertTrue(ObjectContextAction.ASSIGN_TO_QA in actions)
    }

    @Test
    fun `openContextMenuForWorker sets first option as hovered`() {
        val floor = shopFloor(workerObject("worker-simple", TileCoordinate(3, 3)))
        val ctrl = controller(floor, workerNoQa)

        ctrl.openContextMenuForWorker("worker-1", 100f, 100f)

        assertEquals(ObjectContextAction.ASSIGN_TO_MACHINE, ctrl.hoveredOption?.action)
    }

    @Test
    fun `handleContextMenuClick with ASSIGN_TO_MACHINE sets pending worker id`() {
        val floor = shopFloor(workerObject("worker-simple", TileCoordinate(3, 3)))
        val ctrl = controller(floor, workerNoQa)
        ctrl.openContextMenuForWorker("worker-1", 100f, 100f)

        ctrl.handleContextMenuClick()

        assertEquals("worker-1", ctrl.assignmentPendingWorkerId)
        assertTrue(ctrl.hasPendingAssignment)
    }

    @Test
    fun `handleContextMenuClick with no menu returns false`() {
        val floor = shopFloor()
        val ctrl = controller(floor)

        assertFalse(ctrl.handleContextMenuClick())
    }

    @Test
    fun `handleAssignmentClick with no pending assignment returns false`() {
        val floor = shopFloor()
        val ctrl = controller(floor)

        assertFalse(ctrl.handleAssignmentClick(null))
    }

    @Test
    fun `handleAssignmentClick on empty tile clears pending and returns true`() {
        val floor = shopFloor(workerObject("worker-simple", TileCoordinate(3, 3)))
        val ctrl = controller(floor, workerNoQa)
        ctrl.openContextMenuForWorker("worker-1", 100f, 100f)
        ctrl.handleContextMenuClick()

        val handled = ctrl.handleAssignmentClick(null)

        assertTrue(handled)
        assertNull(ctrl.assignmentPendingWorkerId)
    }

    @Test
    fun `cancelPendingAssignment clears the pending worker id`() {
        val floor = shopFloor(workerObject("worker-simple", TileCoordinate(3, 3)))
        val ctrl = controller(floor, workerNoQa)
        ctrl.openContextMenuForWorker("worker-1", 100f, 100f)
        ctrl.handleContextMenuClick()

        ctrl.cancelPendingAssignment()

        assertNull(ctrl.assignmentPendingWorkerId)
        assertFalse(ctrl.hasPendingAssignment)
    }

    @Test
    fun `closeContextMenuIfOpen returns true and clears menu when open`() {
        val floor = shopFloor(workerObject("worker-simple", TileCoordinate(3, 3)))
        val ctrl = controller(floor, workerNoQa)
        ctrl.openContextMenuForWorker("worker-1", 100f, 100f)

        val hadMenu = ctrl.closeContextMenuIfOpen()

        assertTrue(hadMenu)
        assertFalse(ctrl.isContextMenuOpen)
    }

    @Test
    fun `closeContextMenuIfOpen returns false when no menu is open`() {
        val floor = shopFloor()
        val ctrl = controller(floor)

        assertFalse(ctrl.closeContextMenuIfOpen())
    }

    @Test
    fun `clear resets all interaction state`() {
        val floor = shopFloor(workerObject("worker-simple", TileCoordinate(3, 3)))
        val ctrl = controller(floor, workerNoQa)
        ctrl.openContextMenuForWorker("worker-1", 100f, 100f)
        ctrl.handleContextMenuClick()

        ctrl.clear()

        assertNull(ctrl.contextMenu)
        assertNull(ctrl.hoveredOption?.action)
        assertNull(ctrl.assignmentPendingWorkerId)
    }

    @Test
    fun `context menu bounds are clamped within screen bounds`() {
        val floor = shopFloor(workerObject("worker-simple", TileCoordinate(3, 3)))
        val ctrl = controller(floor, workerNoQa)

        ctrl.openContextMenuForWorker("worker-1", 0f, 0f)

        val bounds = assertNotNull(ctrl.contextMenu).bounds
        assertTrue(bounds.x >= 12f)
        assertTrue(bounds.y >= 12f)
    }

    @Test
    fun `a hired worker is offered a costume with its price, dimmed when cash is short, and then can take it off`() {
        val floor = shopFloor(
            workerObject("worker-simple", TileCoordinate(3, 3)),
            workerObject("worker-simple", TileCoordinate(5, 3)).copy(id = "worker-2"),
            cash = 50,
            costumes = listOf(CostumeDefinition("robot-costume", price = 30, speedFactor = 0.7f))
        )
        val ctrl = controller(floor, workerNoQa)
        fun open(workerId: String, action: ObjectContextAction): ObjectContextMenuOption {
            ctrl.openContextMenuForWorker(workerId, 100f, 200f)
            val option = assertNotNull(ctrl.contextMenu).options.single { it.action == action }
            ctrl.updateHover(option.bounds.x + 1f, option.bounds.y + 1f)
            return option
        }

        val offer = open("worker-1", ObjectContextAction.PUT_ON_COSTUME)
        assertEquals("Robot costume $30", ctrl.labelFor("worker-1", offer))
        assertTrue(ctrl.isAffordable(offer))
        ctrl.handleContextMenuClick()
        assertEquals("robot-costume", (floor.findObjectById("worker-1") as PlacedShopObject.Worker).costumeId)
        assertEquals(20, floor.cash)

        assertFalse(ctrl.isAffordable(open("worker-2", ObjectContextAction.PUT_ON_COSTUME)))
        ctrl.handleContextMenuClick()
        assertNull((floor.findObjectById("worker-2") as PlacedShopObject.Worker).costumeId)

        open("worker-1", ObjectContextAction.TAKE_OFF_COSTUME)
        ctrl.handleContextMenuClick()
        assertNull((floor.findObjectById("worker-1") as PlacedShopObject.Worker).costumeId)
        assertEquals(20, floor.cash)
    }

    @Test
    fun `a broken machine is offered a repair with its price, dimmed when cash is short, until it starts`() {
        val floor = shopFloor(
            PlacedShopObject.Machine("machine-1", "press", TileCoordinate(3, 3), isBroken = true, investedCash = 100),
            PlacedShopObject.Machine("machine-2", "press", TileCoordinate(5, 3), isBroken = true),
            cash = 50
        )
        val ctrl = controller(floor)
        fun open(machineId: String): ObjectContextMenuOption {
            ctrl.openContextMenuForMachine(machineId, 100f, 200f)
            return assertNotNull(ctrl.contextMenu).options.first()
        }

        val offer = open("machine-1")
        assertEquals(ObjectContextAction.REPAIR, offer.action)
        assertEquals("Repair $30", ctrl.labelFor("machine-1", offer))
        assertEquals("Sell $0", ctrl.labelFor("machine-1", ctrl.contextMenu!!.options.last()))
        assertTrue(ctrl.isAffordable(offer))
        ctrl.handleContextMenuClick()
        assertEquals(20, floor.cash)
        assertNull(floor.repairQuote("machine-1"))

        assertFalse(ctrl.isAffordable(open("machine-2")))
        assertEquals(ObjectContextAction.SELL, open("machine-1").action)
    }

    @Test
    fun `a machine without upgrades offers a sale at the live price`() {
        val floor = shopFloor(
            PlacedShopObject.Machine("machine-1", "press", TileCoordinate(3, 3), investedCash = 100)
        )
        lateinit var lifecycle: ShiftLifecycleController
        val ctrl = controller(floor, onLifecycle = { lifecycle = it })
        ctrl.openContextMenuForMachine("machine-1", 100f, 100f)

        assertEquals(listOf(ObjectContextAction.SELL), assertNotNull(ctrl.contextMenu).options.map { it.action })
        val sale = ctrl.contextMenu!!.options.single()
        assertEquals("Sell $100", ctrl.labelFor("machine-1", sale))

        lifecycle.startShift()

        assertEquals("Sell $50", ctrl.labelFor("machine-1", sale))

        ctrl.handleContextMenuClick()

        assertNull(floor.findObjectById("machine-1"))
        assertEquals(50, floor.cash)
    }

    @Test
    fun `a spawned unit has no assign or sell entry`() {
        val floor = shopFloor(workerObject("worker-simple", TileCoordinate(3, 3)).copy(isSpawned = true))
        val ctrl = controller(floor, workerNoQa)

        ctrl.openContextMenuForWorker("worker-1", 100f, 100f)

        assertNull(ctrl.contextMenu, "no assign, sell or upgrade entry, so no menu")
    }

    @Test
    fun `a visitor has no menu, even with a profile that has an upgrade`() {
        val upgradable = workerNoQa.copy(upgradeTree = BinaryUpgradeTree(leftUpgradeId = workerWithQa.id))
        val visitor = workerObject(upgradable.id, TileCoordinate(3, 3))
            .copy(workerRole = WorkerRole.VISITOR, isSpawned = true)
        val floor = ShopFloor(
            blueprint = blueprint,
            machineSpecsById = emptyMap(),
            snapshot = ShopFloorSnapshot(placements = listOf(visitor)),
            availableUpgradeIds = listOf(workerWithQa.id)
        )
        val ctrl = controller(floor, upgradable, workerWithQa)

        ctrl.openContextMenuForWorker(visitor.id, 100f, 100f)

        assertNull(ctrl.contextMenu)
    }

    private fun workerObject(catalogId: String, tile: TileCoordinate): PlacedShopObject.Worker {
        return PlacedShopObject.Worker(
            id = "worker-1",
            catalogId = catalogId,
            position = tile,
            orientation = Orientation.SOUTH,
            workerRole = WorkerRole.PRODUCER_OPERATOR
        )
    }
}
