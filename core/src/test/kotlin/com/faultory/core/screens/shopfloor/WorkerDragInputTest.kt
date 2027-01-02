package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.Input
import com.badlogic.gdx.InputMultiplexer
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.Viewport
import com.faultory.core.config.GameConfig
import com.faultory.core.config.UiMetrics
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
import com.faultory.core.controls.ControlAction
import com.faultory.core.controls.KeyBindings
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.encounters.EventBus
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.WorkerAssignedEvent
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemoryPlayerPreferencesRepository
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.save.InMemoryTutorialProgressRepository
import com.faultory.core.save.SaveRepository
import com.faultory.core.screens.worldview.CameraBounds
import com.faultory.core.screens.worldview.CameraInput
import com.faultory.core.screens.worldview.CameraRig
import com.faultory.core.screens.worldview.PanKeys
import com.faultory.core.screens.worldview.PointerState
import com.faultory.core.shop.AssignmentTarget
import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.TileCoordinate
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Drives the screen's real input chain, so what the camera receives is what a player's mouse gives it. */
class WorkerDragInputTest {
    private val width = GameConfig.virtualWidth.toInt()
    private val height = GameConfig.virtualHeight.toInt()
    private val workerTile = TileCoordinate(3, 5)
    private val machineTile = TileCoordinate(12, 8)
    private val lockedMachineTile = TileCoordinate(14, 8)
    private val postTile = TileCoordinate(7, 4)
    private val emptyTile = TileCoordinate(10, 8)

    @Test
    fun `dragging a worker onto a machine assigns it and never pans`() {
        val rig = Rig()

        rig.press(workerTile)
        rig.dragTo(machineTile)
        assertFalse(rig.camera.isGrabbing)
        rig.release(machineTile)

        assertEquals("press", rig.worker.assignedMachineId)
    }

    @Test
    fun `the drag still shows while its assignment is published, and not after`() {
        val rig = Rig()
        val draggedAtAssignment = mutableListOf<String?>()
        rig.events.subscribe { if (it is WorkerAssignedEvent) draggedAtAssignment += rig.drag.draggedWorkerId }

        rig.drag(workerTile, machineTile)

        assertEquals(listOf<String?>("worker-1"), draggedAtAssignment)
        assertNull(rig.drag.draggedWorkerId)
    }

    @Test
    fun `dragging a worker onto a belt-side post assigns that post`() {
        val rig = Rig()

        rig.drag(workerTile, postTile)

        assertEquals(postTile, rig.worker.qaPostTile)
    }

    @Test
    fun `a drop elsewhere or a movement under the threshold changes nothing`() {
        val rig = Rig()
        val start = rig.screenOf(workerTile)
        val under = UiMetrics.machineDragMinimumMagnitudePx.toInt() - 1

        rig.drag(workerTile, emptyTile)
        rig.press(workerTile)
        rig.input.touchUp(start.first + under, start.second, 0, Input.Buttons.LEFT)

        assertNull(rig.worker.assignedMachineId)
        assertNull(rig.worker.qaPostTile)
        assertNull(rig.blink.target)
        assertFalse(rig.camera.isGrabbing)
    }

    @Test
    fun `a rejected drop blinks the target`() {
        val rig = Rig()

        rig.drag(workerTile, lockedMachineTile)

        assertEquals(BlinkTarget.PlacedUnit("locked-press"), rig.blink.target)
    }

    @Test
    fun `a rejected pending click blinks the post and keeps the assignment pending`() {
        val rig = Rig("operator")
        rig.pendAssignment()

        rig.press(postTile)

        assertEquals(BlinkTarget.Tile(postTile), rig.blink.target)
        assertEquals("worker-1", rig.assignment.assignmentPendingWorkerId)
    }

    @Test
    fun `a pending assignment accepts a click on a post`() {
        val rig = Rig()
        rig.pendAssignment()

        rig.press(postTile)

        assertEquals(postTile, rig.worker.qaPostTile)
        assertNull(rig.assignment.assignmentPendingWorkerId)
    }

    @Test
    fun `a rejected menu qa assignment blinks the worker`() {
        val rig = Rig(beltPresent = false)
        rig.openMenu()
        val options = rig.assignment.contextMenu!!.options
        val qa = options.first { it.action == ObjectContextAction.ASSIGN_TO_QA }.bounds
        rig.assignment.updateHover(qa.x + 1f, qa.y + 1f)

        rig.assignment.handleContextMenuClick()

        assertEquals(BlinkTarget.PlacedUnit("worker-1"), rig.blink.target)
    }

    @Test
    fun `the auto-assign button staffs a machine for an idle worker`() {
        val rig = Rig()
        rig.stockBank()

        rig.pressAutoAssign()

        assertEquals("press", rig.worker.assignedMachineId)
        assertNull(rig.blink.target)
    }

    @Test
    fun `right click, escape and shift end cancel the drag`() {
        val cancels: List<Rig.() -> Unit> = listOf(
            { input.touchDown(0, 0, 0, Input.Buttons.RIGHT) },
            { input.keyDown(Input.Keys.ESCAPE) },
            { endShift() }
        )
        for (cancel in cancels) {
            val rig = Rig()
            rig.press(workerTile)
            rig.dragTo(machineTile)

            rig.cancel()
            rig.release(machineTile)

            assertFalse(rig.drag.isActive)
            assertNull(rig.worker.assignedMachineId)
            assertFalse(rig.menuOpened)
        }
    }

    @Test
    fun `resting on a bank card opens its item card, and leaving closes it`() {
        val rig = Rig()
        rig.stockBank()
        rig.pointAtCard(0)
        rig.itemCard.update(0f)

        rig.itemCard.update(UiMetrics.itemCardRestSeconds - 0.01f)
        assertNull(rig.itemCard.offer)
        rig.itemCard.update(0.02f)
        assertEquals("all-round", rig.itemCard.offer?.catalogId)

        rig.pointAt(emptyTile)
        assertNull(rig.itemCard.offer)
        rig.itemCard.update(0f)

        rig.pointAtCard(0)
        rig.itemCard.update(0f)
        assertNull(rig.itemCard.offer, "the rest starts again")
    }

    @Test
    fun `a right-clicked card stays until a click elsewhere, which only closes it`() {
        val rig = Rig()
        rig.stockBank()

        rig.clickCard(0, Input.Buttons.RIGHT)
        rig.pointAt(emptyTile)
        rig.itemCard.update(1f)
        assertEquals("all-round", rig.itemCard.offer?.catalogId)

        rig.press(workerTile)
        rig.dragTo(machineTile)
        rig.release(machineTile)

        assertNull(rig.itemCard.offer)
        assertNull(rig.worker.assignedMachineId)
        assertFalse(rig.camera.isGrabbing)

        rig.clickCard(0, Input.Buttons.RIGHT)
        rig.clickCard(1, Input.Buttons.LEFT)
        assertNull(rig.itemCard.offer)
        assertNull(rig.selectedCardId)
    }

    @Test
    fun `Esc closes an item card of either kind before it opens the menu`() {
        val rig = Rig()
        rig.stockBank()

        rig.clickCard(0, Input.Buttons.RIGHT)
        rig.escape()
        assertNull(rig.itemCard.offer)

        rig.pointAtCard(1)
        rig.itemCard.update(0f)
        rig.itemCard.update(1f)
        assertEquals("press", rig.itemCard.offer?.catalogId)
        rig.escape()
        rig.itemCard.update(1f)
        assertNull(rig.itemCard.offer, "stays closed while the pointer rests")
        assertFalse(rig.menuOpened)

        rig.escape()
        assertTrue(rig.menuOpened)
    }

    @Test
    fun `a rebound key pauses and the old one does not`() {
        val rig = Rig()
        rig.keys.bind(ControlAction.PAUSE, Input.Keys.P)

        assertFalse(rig.input.keyDown(Input.Keys.SPACE))
        assertFalse(rig.isPaused)
        assertTrue(rig.input.keyDown(Input.Keys.P))
        assertTrue(rig.isPaused)
    }

    @Test
    fun `a spawned worker cannot be dragged`() {
        val rig = Rig(isSpawned = true)

        rig.press(workerTile)
        rig.dragTo(machineTile)

        assertFalse(rig.drag.isActive)
    }

    @Test
    fun `targets glow during a drag or a pending assignment and refresh at an interval`() {
        val rig = Rig()
        val glow = AssignmentGlow(rig.floor, rig.catalog, rig.drag, rig.assignment)
        val press = AssignmentTarget.Machine("press")

        rig.press(workerTile)
        glow.update(0f)
        assertEquals(emptySet(), glow.targets, "a press is not yet a drag")

        rig.dragTo(machineTile)
        glow.update(0f)
        assertTrue(press in glow.targets)

        rig.floor.sell("press", isShiftStarted = false)
        glow.update(UiMetrics.assignmentGlowRefreshSeconds / 2f)
        assertTrue(press in glow.targets, "not asked again before the interval")
        glow.update(UiMetrics.assignmentGlowRefreshSeconds)
        assertFalse(press in glow.targets)

        rig.release(emptyTile)
        glow.update(0f)
        assertEquals(emptySet(), glow.targets)

        rig.pendAssignment()
        glow.update(0f)
        assertTrue(glow.targets.isNotEmpty())
    }

    @Test
    fun `a Mac Control-click opens the right-click menu and never pans`() {
        val rig = Rig(controlClick = ControlClick(isMac = true, isControlDown = { true }))

        rig.press(workerTile)

        assertEquals("worker-1", rig.assignment.contextMenu?.objectId)
        rig.press(emptyTile)
        assertNull(rig.assignment.contextMenu)
        assertFalse(rig.camera.isGrabbing)
        assertFalse(rig.drag.isActive)
    }

    @Test
    fun `Control-click stays a left click elsewhere`() {
        val rig = Rig(controlClick = ControlClick(isMac = false, isControlDown = { true }))

        rig.press(workerTile)

        assertNull(rig.assignment.contextMenu)
    }

    @Test
    fun `a press the hint takes reaches nothing else, and any other press does`() {
        var takes = true
        val rig = Rig(hints = { _, _ -> takes })

        rig.press(workerTile)
        rig.dragTo(machineTile)
        rig.release(machineTile)
        assertNull(rig.worker.assignedMachineId)
        assertFalse(rig.camera.isGrabbing)

        takes = false
        rig.drag(workerTile, machineTile)
        assertEquals("press", rig.worker.assignedMachineId)
    }

    /** A window at virtual-screen size over a camera at rest, without the natives a real one needs. */
    private inner class WindowViewport(
        private val centerX: () -> Float,
        private val centerY: () -> Float
    ) : Viewport() {
        override fun unproject(touchCoords: Vector3): Vector3 = touchCoords.set(
            touchCoords.x + centerX() - width / 2f,
            height - touchCoords.y + centerY() - height / 2f,
            0f
        )
    }

    private inner class Rig(
        workerCatalogId: String = "all-round",
        isSpawned: Boolean = false,
        beltPresent: Boolean = true,
        hints: HintClicks = HintClicks.NONE,
        controlClick: ControlClick = ControlClick(isMac = false)
    ) {
        var menuOpened = false
            private set

        val events = EventBus()
        private val machines = listOf(spec("press", "all-round"), spec("locked-press", "nobody"))

        val floor = ShopFloor(
            blueprint = ShopBlueprint(
                id = "shop", qualityThresholdPercent = 90f, shiftLengthSeconds = 60f,
                conveyorBelts = if (beltPresent) {
                    val ends = listOf(TileCoordinate(5, 5), TileCoordinate(8, 5))
                    listOf(ConveyorBelt("belt-1", ends))
                } else {
                    emptyList()
                }
            ),
            machineSpecsById = machines.associateBy { it.id },
            events = ShopFloorEvents(events),
            snapshot = ShopFloorSnapshot(
                placements = listOf(
                    PlacedShopObject.Worker(
                        id = "worker-1", catalogId = workerCatalogId, position = workerTile,
                        workerRole = WorkerRole.PRODUCER_OPERATOR, isSpawned = isSpawned
                    ),
                    PlacedShopObject.Machine("press", "press", machineTile, Orientation.NORTH),
                    PlacedShopObject.Machine("locked-press", "locked-press", lockedMachineTile, Orientation.NORTH)
                )
            )
        )
        val catalog = CatalogLookup(
            ShopCatalog(
                workers = listOf(allRound, operatorOnly),
                machines = machines,
                products = emptyList()
            )
        )
        val camera = CameraRig(CameraBounds.of(floor.blueprint.camera, SHOP_PLAY_WINDOW))
        private val uiViewport = WindowViewport({ width / 2f }, { height / 2f })
        private val worldViewport = WindowViewport(camera::renderCenterX, camera::renderCenterY)
        private val pointer = PointerState(uiViewport, worldViewport, camera.bounds)
        private val lifecycle = ShiftLifecycleController(
            host = object : ShiftLifecycleHost {
                override val tutorialProgressRepository = InMemoryTutorialProgressRepository()
                override val levelIds: List<String> = emptyList()
                override val saveRepository: SaveRepository = InMemorySaveRepository()
                override fun openLevel(level: LevelDefinition) {}
                override fun openFactoryMap() {}
            },
            level = LevelDefinition(
                id = "lvl", shopAssetPath = "s.json", starThresholds = LevelStarThresholds(5, 10, 15),
                availableWorkerIds = emptyList(), availableMachineIds = emptyList()
            ),
            nextLevel = null,
            shopFloor = floor,
            workerProfilesById = catalog.workerProfilesById,
            initialSave = GameSave.forLevel("s", "shop", emptyList(), emptyList())
        )
        private val bankPanel = BankPanel(catalog)
        val blink = FailureBlinkController()
        private val commands = AssignmentCommands(floor, catalog, blink, lifecycle)
        val drag = WorkerDragController(floor, commands)
        val itemCard = ItemCardOverlay(bankPanel, { true }, { listOf(ItemCardLine(it.catalogId)) }, { _, _ -> 20f })
        private val upgradeFlow = UpgradeFlowController(floor, catalog, lifecycle)
        val assignment = WorkerAssignmentController(floor, catalog, bankPanel, commands, lifecycle, upgradeFlow)
        val keys = KeyBindings(InMemoryPlayerPreferencesRepository())
        private val shopInput = ShopFloorInput(
            shopFloor = floor,
            pointerState = pointer,
            hoverState = HoverState(),
            bankPanel = bankPanel,
            controllers = ShopFloorControllers(
                placement = PlacementController(floor, catalog, bankPanel, lifecycle),
                workerAssignment = assignment,
                machineDrag = MachineDragController(floor, blink, lifecycle),
                workerDrag = drag,
                upgradeFlow = upgradeFlow,
                itemCard = itemCard,
                hints = hints,
                keys = keys,
                openMenu = { menuOpened = true }
            ),
            shiftLifecycle = lifecycle,
            controlClick = controlClick
        )
        val input = InputMultiplexer(
            shopInput,
            CameraInput(camera, pointer, ShopCameraGate(bankPanel, assignment, lifecycle, upgradeFlow), {
                PanKeys.withArrows(keys)
            })
        )

        val isPaused: Boolean get() = lifecycle.isPaused
        val worker: PlacedShopObject.Worker get() = floor.findObjectById("worker-1") as PlacedShopObject.Worker

        fun screenOf(tile: TileCoordinate): Pair<Int, Int> {
            val half = GameConfig.tileSize / 2f
            val x = floor.grid.worldXFor(tile) + half - camera.renderCenterX() + width / 2f
            val y = floor.grid.worldYFor(tile) + half - camera.renderCenterY() + height / 2f
            return x.roundToInt() to height - y.roundToInt()
        }

        fun press(tile: TileCoordinate) {
            val (x, y) = screenOf(tile)
            input.touchDown(x, y, 0, Input.Buttons.LEFT)
        }

        fun dragTo(tile: TileCoordinate) {
            val (x, y) = screenOf(tile)
            input.touchDragged(x, y, 0)
        }

        fun release(tile: TileCoordinate) {
            val (x, y) = screenOf(tile)
            input.touchUp(x, y, 0, Input.Buttons.LEFT)
        }

        fun drag(from: TileCoordinate, to: TileCoordinate) {
            press(from)
            dragTo(to)
            release(to)
        }

        fun pressAutoAssign() {
            val button = assertNotNull(bankPanel.autoAssignBounds)
            val x = (button.x + button.width / 2f).roundToInt()
            val y = height - (button.y + button.height / 2f).roundToInt()
            input.mouseMoved(x, y)
            input.touchDown(x, y, 0, Input.Buttons.LEFT)
        }

        /** Puts one worker and one machine card in the bank. */
        fun stockBank() {
            bankPanel.rebuild(
                LevelDefinition(
                    id = "lvl", shopAssetPath = "s.json", starThresholds = LevelStarThresholds(5, 10, 15),
                    availableWorkerIds = listOf("all-round"), availableMachineIds = listOf("press")
                ),
                EvaluationContext(InMemorySaveRepository(), EncounterProgress(), ConditionLibrary())
            )
            bankPanel.layout()
        }

        private fun screenOf(card: Rectangle): Pair<Int, Int> =
            (card.x + card.width / 2f).roundToInt() to height - (card.y + card.height / 2f).roundToInt()

        fun pointAtCard(index: Int) {
            val (x, y) = screenOf(bankPanel.entries[index].bounds)
            input.mouseMoved(x, y)
        }

        fun clickCard(index: Int, button: Int) {
            pointAtCard(index)
            val (x, y) = screenOf(bankPanel.entries[index].bounds)
            input.touchDown(x, y, 0, button)
            input.touchUp(x, y, 0, button)
        }

        fun pointAt(tile: TileCoordinate) {
            val (x, y) = screenOf(tile)
            input.mouseMoved(x, y)
        }

        fun escape() = input.keyDown(Input.Keys.ESCAPE)

        val selectedCardId: String? get() = bankPanel.selectedKey?.catalogId

        fun endShift() = shopInput.clearInteractionStateForShiftEnd()

        fun openMenu() = assignment.openContextMenuForWorker("worker-1", 100f, 100f)

        fun pendAssignment() {
            openMenu()
            assignment.handleContextMenuClick()
        }
    }

    private fun spec(id: String, operatorId: String) = MachineSpec(
        id = id, level = 1, type = MachineType.PRODUCER, manuality = Manuality.HUMAN_OPERATED,
        skin = "s", installCost = 1, operationDurationSeconds = 1f,
        shape = listOf(MachineShapeTile(0, 0)),
        slots = listOf(MachineSlotSpec(0, 0, Orientation.NORTH, MachineSlotType.OPERATOR)),
        minimumOperatorWorkerIds = listOf(operatorId),
        recipe = MachineRecipe(inputs = emptyList(), outputProductId = "wheel", durationSeconds = 1f, defectChance = 0f)
    )

    private val operatorRole = WorkerRoleProfile(WorkerRole.PRODUCER_OPERATOR, 1f, defectChance = 0f)
    private val operatorOnly = WorkerProfile(
        id = "operator", level = 1, hireCost = 50, walkSpeed = 200f, skin = "s",
        roleProfiles = listOf(operatorRole)
    )
    private val allRound = WorkerProfile(
        id = "all-round", level = 1, hireCost = 60, walkSpeed = 200f, skin = "s",
        roleProfiles = listOf(
            operatorRole,
            WorkerRoleProfile(
                role = WorkerRole.QA, taskDurationSeconds = 1f, inspectionDurationSeconds = 1f,
                detectionAccuracy = 0.8f, faultyProductStrategy = FaultyProductStrategy.DESTROY,
                acceptedProductIds = listOf("wheel")
            )
        )
    )
}
