package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.content.ShopCatalog
import com.faultory.core.content.WorkerProfile
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.encounters.EventBus
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.screens.worldview.CameraBounds
import com.faultory.core.screens.worldview.CameraRig
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.i18n.useShippedTexts
import com.faultory.core.tutorial.ActiveHint
import com.faultory.core.tutorial.HintDefinition
import com.faultory.core.tutorial.HintGesture
import com.faultory.core.tutorial.HintMark
import com.faultory.core.tutorial.HintSituation
import com.faultory.core.tutorial.HintSkill
import com.faultory.core.tutorial.HintStep
import com.faultory.core.tutorial.HintTarget
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HintOverlayTest {

    @BeforeTest
    fun setUp() = useShippedTexts()

    private val floor = ShopFloor(
        blueprint = ShopBlueprint(
            id = "shop", qualityThresholdPercent = 90f, shiftLengthSeconds = 60f,
            conveyorBelts = emptyList()
        ),
        machineSpecsById = emptyMap(),
        events = ShopFloorEvents(EventBus()),
        snapshot = ShopFloorSnapshot(
            placements = listOf(
                PlacedShopObject.Machine("near", "m", TileCoordinate(12, 8), Orientation.NORTH),
                PlacedShopObject.Machine("other", "m", TileCoordinate(20, 12), Orientation.NORTH),
                PlacedShopObject.Machine("far", "m", TileCoordinate(200, 8), Orientation.NORTH)
            )
        )
    )
    private val camera = CameraRig(CameraBounds.of(floor.blueprint.camera, SHOP_PLAY_WINDOW))
    private val worker =
        WorkerProfile("w", level = 1, hireCost = 0, walkSpeed = 1f, skin = "", roleProfiles = emptyList())
    private val bankPanel = BankPanel(CatalogLookup(ShopCatalog(listOf(worker), emptyList(), emptyList()))).apply {
        val level = LevelDefinition(
            "level", "shops/shop.json", LevelStarThresholds(1, 2, 3),
            availableWorkerIds = listOf(worker.id), availableMachineIds = emptyList()
        )
        rebuild(level, EvaluationContext(InMemorySaveRepository(), EncounterProgress(), ConditionLibrary()))
        layout()
    }
    private val closed = mutableListOf<String>()
    private var isVisible = true

    private fun overlay(isMac: Boolean = false) = HintOverlay(
        shopFloor = floor,
        bankPanel = bankPanel,
        camera = camera,
        visibility = { isVisible },
        textWidth = { it.length * 8f },
        onClose = closed::add,
        isMac = isMac
    )

    private fun hint(
        vararg marks: HintMark,
        step: HintStep = HintStep.LINE,
        gesture: HintGesture = HintGesture.CLICK
    ) = ActiveHint(
        HintDefinition(
            "quality-low", HintSkill.ADD_QA, emptyList(), HintSituation.CARD_SELECTED, HintTarget.UNIT, gesture, 1
        ),
        marks.toList(),
        step
    )

    private fun layoutOf(active: ActiveHint, isMac: Boolean = false): HintLayout {
        val overlay = overlay(isMac)
        overlay.update(active, 0f)
        return assertNotNull(overlay.layout)
    }

    @Test
    fun `a target off screen gets an edge arrow and the camera stays`() {
        val before = camera.currentShot()

        val layout = layoutOf(hint(HintMark.Placed("far")))

        assertTrue(layout.highlights.isEmpty())
        val arrow = layout.arrows.single()
        assertTrue(camera.bounds.windowContains(arrow.tipX, arrow.tipY))
        assertTrue(arrow.directionX > 0.99f)
        assertEquals(before, camera.currentShot())
    }

    @Test
    fun `two targets both show, with the line on screen and clear of them`() {
        val layout = layoutOf(hint(HintMark.Placed("near"), HintMark.Placed("other"), gesture = HintGesture.DRAG))

        assertEquals(2, layout.highlights.size)
        val box = assertNotNull(layout.line).box
        assertTrue(Rectangle(0f, 0f, GameConfig.virtualWidth, GameConfig.virtualHeight).contains(box))
        val icon = assertNotNull(layout.icon).bounds
        assertTrue(layout.highlights.none { it.overlaps(box) || it.overlaps(icon) })
        assertFalse(icon.overlaps(box))
    }

    @Test
    fun `the line stays on screen and clear of a target at the screen's edge`() {
        val layout = layoutOf(hint(HintMark.QualityMeter, HintMark.AutoAssignButton))

        val box = assertNotNull(layout.line).box
        assertEquals(2, layout.highlights.size)
        assertTrue(Rectangle(0f, 0f, GameConfig.virtualWidth, GameConfig.virtualHeight).contains(box))
        assertTrue(layout.highlights.none { it.overlaps(box) })
    }

    @Test
    fun `free tiles get one arrow only when none of them shows`() {
        val near = HintMark.Tile(TileCoordinate(5, 5))
        val far = HintMark.Tile(TileCoordinate(200, 5))

        assertTrue(layoutOf(hint(near, far)).arrows.isEmpty())
        assertEquals(1, layoutOf(hint(far, HintMark.Tile(TileCoordinate(201, 5)))).arrows.size)
    }

    @Test
    fun `the steps add up`() {
        val glow = layoutOf(hint(HintMark.Placed("near"), step = HintStep.GLOW))
        val gesture = layoutOf(hint(HintMark.Placed("near"), step = HintStep.GESTURE))

        assertNull(glow.icon)
        assertNull(glow.line)
        assertNotNull(gesture.icon)
        assertNull(gesture.line)
    }

    @Test
    fun `only a Mac shows Control beside a right-click`() {
        val rightClick = hint(HintMark.Placed("near"), gesture = HintGesture.RIGHT_CLICK)

        val layout = layoutOf(rightClick, isMac = true)
        val icon = assertNotNull(layout.icon)
        val controlClick = assertNotNull(icon.controlClick)
        val box = assertNotNull(layout.line).box
        assertFalse(controlClick.mouse.overlaps(icon.mouse))
        assertFalse(controlClick.key.overlaps(icon.mouse))
        assertFalse(controlClick.key.overlaps(controlClick.mouse))
        for (part in listOf(controlClick.key, controlClick.mouse)) {
            assertEquals(icon.bounds, Rectangle(icon.bounds).merge(part))
            assertTrue(layout.highlights.none { it.overlaps(part) })
            assertFalse(part.overlaps(box))
        }
        assertNull(layoutOf(rightClick).icon?.controlClick)
        assertNull(layoutOf(hint(HintMark.Placed("near")), isMac = true).icon?.controlClick)
    }

    @Test
    fun `only the close button takes a click`() {
        val overlay = overlay()
        overlay.update(hint(HintMark.Placed("near")), 0f)
        val line = assertNotNull(overlay.layout?.line)
        val target = overlay.layout!!.highlights.single()

        assertFalse(overlay.closeAt(line.box.x + 1f, line.box.y + 1f))
        assertFalse(overlay.closeAt(target.x + 1f, target.y + 1f))
        assertEquals(emptyList(), closed)
        assertTrue(overlay.closeAt(line.close.x + 1f, line.close.y + 1f))
        assertEquals(listOf("quality-low"), closed)
    }

    @Test
    fun `hidden chrome draws no hint and takes no click`() {
        val overlay = overlay()
        overlay.update(hint(HintMark.Placed("near")), 0f)
        val close = assertNotNull(overlay.layout?.line).close

        isVisible = false
        assertFalse(overlay.closeAt(close.x + 1f, close.y + 1f))
        overlay.update(hint(HintMark.Placed("near")), 0f)
        assertNull(overlay.layout)
    }
}
