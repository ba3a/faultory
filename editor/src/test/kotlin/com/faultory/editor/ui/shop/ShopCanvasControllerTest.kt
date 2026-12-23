package com.faultory.editor.ui.shop

import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.TerrainRegion
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TilePin
import com.faultory.core.shop.TileRect
import com.faultory.core.shop.WallPin
import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.LevelCollection
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.SelectionBus
import com.faultory.editor.ui.tree.SelectionHold
import com.faultory.editor.validation.SceneryIssues
import com.faultory.editor.validation.Severity
import com.faultory.editor.validation.ValidationContext
import com.faultory.editor.validation.ValidatorRegistry
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShopCanvasControllerTest {
    private lateinit var root: Path
    private lateinit var session: EditorSession
    private lateinit var canvas: ShopCanvasController
    private val bus = SelectionBus
    private val path = "shops/wheel-works.json"
    private val selection = AssetSelection.Blueprint(path)
    private val blueprint: ShopBlueprint get() = session.document.blueprints.getValue(path)
    private val belts get() = blueprint.conveyorBelts
    private val scenery get() = blueprint.scenery

    @BeforeTest
    fun setUp() {
        bus.reset()
        root = EditorFixtures.copyToTempDir("shop-canvas-")
        session = EditorSession(AssetRepository(root), bus)
        canvas = ShopCanvasController(session, bus)
        bus.select(selection)
    }

    @AfterTest
    fun tearDown() {
        bus.reset()
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    private fun tile(x: Int, y: Int) = TileCoordinate(x, y)

    private fun drag(from: TileCoordinate, vararg to: TileCoordinate) {
        canvas.press(from)
        to.forEach(canvas::drag)
        canvas.release()
    }

    private fun click(at: TileCoordinate) = drag(at)

    private fun belt(id: String) = belts.single { it.id == id }

    /** The fixture's one belt runs from (3, 13) to (10, 13). */
    private val shipped = ConveyorBelt("belt-a", listOf(TileCoordinate(3, 13), TileCoordinate(10, 13)))

    private fun assertOneStep(before: ShopBlueprint) {
        session.undo()
        assertEquals(before, blueprint)
        assertFalse(session.history.canUndo)
    }

    @Test
    fun `moving a belt point is one undo step and keeps the blueprint selected`() {
        val before = blueprint

        drag(tile(10, 13), tile(11, 13), tile(12, 14))

        assertEquals(listOf(tile(3, 13), tile(12, 14)), belt("belt-a").checkpoints)
        assertEquals(selection, bus.current)
        assertEquals("belt-a", canvas.selectedBelt)
        assertEquals(1, canvas.selectedPoint)
        assertOneStep(before)
    }

    @Test
    fun `dragging a belt's line moves all of it and a click beside deselects`() {
        drag(tile(5, 13), tile(6, 14), tile(7, 15))

        assertEquals(listOf(tile(5, 15), tile(12, 15)), belt("belt-a").checkpoints)

        click(tile(30, 6))

        assertNull(canvas.selectedBelt)
        assertEquals(selection, bus.current)
    }

    @Test
    fun `dragging with draw belt starts a belt with a free id`() {
        canvas.tool = ShopTool.DRAW_BELT
        val before = blueprint

        drag(tile(20, 6), tile(22, 6), tile(24, 6))

        assertEquals(listOf(tile(20, 6), tile(24, 6)), belt("belt").checkpoints)
        assertEquals("belt", canvas.selectedBelt)
        assertOneStep(before)

        session.redo()
        canvas.tool = ShopTool.SELECT
        click(tile(30, 8))
        canvas.tool = ShopTool.DRAW_BELT
        click(tile(20, 9))

        assertEquals("belt-2", canvas.selectedBelt)
    }

    @Test
    fun `draw belt extends and inserts into the selected belt`() {
        canvas.tool = ShopTool.DRAW_BELT
        click(tile(5, 13))

        click(tile(10, 16))
        click(tile(6, 13))

        assertEquals(listOf(tile(3, 13), tile(6, 13), tile(10, 13), tile(10, 16)), belt("belt-a").checkpoints)
    }

    @Test
    fun `right click removes a point, but a belt keeps two`() {
        canvas.tool = ShopTool.DRAW_BELT
        click(tile(5, 13))
        click(tile(10, 16))

        canvas.secondaryClick(tile(10, 13))

        assertEquals(listOf(tile(3, 13), tile(10, 16)), belt("belt-a").checkpoints)

        canvas.secondaryClick(tile(10, 16))

        assertEquals(2, belt("belt-a").checkpoints.size)
        assertNotNull(canvas.message)
    }

    @Test
    fun `delete removes the selected point, then the selected belt`() {
        canvas.tool = ShopTool.DRAW_BELT
        click(tile(5, 13))
        click(tile(10, 16))

        canvas.delete()

        assertEquals(shipped, belt("belt-a"))

        canvas.tool = ShopTool.SELECT
        click(tile(5, 13))
        canvas.delete()

        assertEquals(emptyList(), belts)
        assertEquals(selection, bus.current)
    }

    @Test
    fun `delete on the only point of a new belt removes the belt`() {
        canvas.tool = ShopTool.DRAW_BELT
        click(tile(20, 6))

        canvas.delete()

        assertEquals(listOf(shipped), belts)
    }

    @Test
    fun `delete removes a belt with no tile between its two points`() {
        canvas.tool = ShopTool.DRAW_BELT
        drag(tile(20, 6), tile(21, 6))

        canvas.delete()

        assertEquals(listOf(shipped), belts)
        assertNull(canvas.message)
    }

    @Test
    fun `an edit of a belt with a duplicate id leaves the other one as it is`() {
        val twin = ConveyorBelt("belt-a", listOf(tile(20, 6), tile(24, 6)))
        session.updateBlueprint(path, blueprint.copy(conveyorBelts = belts + twin))

        drag(tile(10, 13), tile(12, 14))

        assertEquals(listOf(shipped.copy(checkpoints = listOf(tile(3, 13), tile(12, 14))), twin), belts)

        click(tile(20, 6))

        assertNull(canvas.selectedBelt)

        session.undo()
        click(tile(5, 13))
        canvas.delete()

        assertEquals(listOf(twin), belts)
    }

    @Test
    fun `painting adds a region in one step and right click removes the topmost one`() {
        canvas.tool = ShopTool.PAINT_TERRAIN
        canvas.terrain = "yard"
        val before = blueprint

        drag(tile(2, 6), tile(3, 6), tile(4, 8))

        assertEquals(listOf(TerrainRegion(TileRect(2, 6, 3, 3), "yard")), scenery.regions)
        assertOneStep(before)

        session.redo()
        canvas.terrain = "floor"
        drag(tile(3, 7))
        canvas.secondaryClick(tile(3, 7))

        assertEquals(listOf(TerrainRegion(TileRect(2, 6, 3, 3), "yard")), scenery.regions)
    }

    @Test
    fun `a tile pin takes the nearest vertex, is replaced there and removed`() {
        canvas.tool = ShopTool.PIN_TILE
        assertEquals(0.5f, canvas.pointerOffset)
        canvas.tileId = "floor_full"
        val before = blueprint

        drag(tile(5, 6), tile(6, 6))

        assertEquals(listOf(TilePin(5, 6, "floor_full")), scenery.tilePins)
        assertOneStep(before)

        session.redo()
        canvas.tileId = "yard_full"
        click(tile(5, 6))

        assertEquals(listOf(TilePin(5, 6, "yard_full")), scenery.tilePins)

        canvas.secondaryClick(tile(5, 6))

        assertEquals(emptyList(), scenery.tilePins)
    }

    @Test
    fun `a tile pin outside the scenery is refused`() {
        canvas.tool = ShopTool.PIN_TILE

        click(tile(1000, 1000))

        assertEquals(emptyList(), scenery.tilePins)
        assertNotNull(canvas.message)
    }

    @Test
    fun `a wall pin goes only on the ring outside the floor`() {
        canvas.tool = ShopTool.PIN_WALL
        assertEquals(0f, canvas.pointerOffset)

        click(tile(5, 6))

        assertEquals(emptyList(), scenery.wallPins)
        assertNotNull(canvas.message)

        val ring = tile(5, blueprint.floor.maxY + 1)
        val before = blueprint
        click(ring)

        assertEquals(listOf(WallPin(ring.x, ring.y, "brick_far")), scenery.wallPins)
        assertNull(canvas.message)
        assertOneStep(before)

        session.redo()
        canvas.secondaryClick(ring)

        assertEquals(emptyList(), scenery.wallPins)
    }

    @Test
    fun `a floor edit keeps a wall pin that leaves the ring, and it is reported`() {
        canvas.tool = ShopTool.PIN_WALL
        click(tile(5, 20))
        canvas.tool = ShopTool.AREAS

        drag(tile(10, 19), tile(10, 22))

        assertEquals(TileRect(0, 4, 40, 19), blueprint.floor)
        assertEquals(listOf(WallPin(5, 20, "brick_far")), scenery.wallPins)
        assertTrue(SceneryIssues.of(blueprint, session.document).any { it.fieldName == "scenery.wallPins[0]" })
    }

    @Test
    fun `each area is edited in one step`() {
        canvas.tool = ShopTool.AREAS
        for (area in ShopArea.entries) {
            canvas.area = area
            val before = blueprint
            val rect = area.of(before)

            drag(tile(rect.maxX, rect.y + 1), tile(rect.maxX + 1, rect.y + 1), tile(rect.maxX + 2, rect.y + 1))

            assertEquals(rect.copy(width = rect.width + 2), area.of(blueprint), area.label)
            assertOneStep(before)
        }
    }

    @Test
    fun `every change selects the blueprint again, so the inspector follows`() {
        var announced = 0
        bus.addListener { announced++ }
        canvas.tool = ShopTool.PIN_TILE

        click(tile(5, 6))

        assertEquals(1, announced)
    }

    @Test
    fun `an invalid value in the form holds the canvas back until the author gives it up`() {
        var asked = 0
        bus.hold = object : SelectionHold {
            override val isHolding = true
            override fun ask(proceed: () -> Unit, stay: () -> Unit) {
                asked++
                stay()
            }
            override fun discard() = Unit
        }

        drag(tile(10, 13), tile(12, 13))
        canvas.secondaryClick(tile(10, 13))
        canvas.delete()

        assertEquals(listOf(shipped), belts)
        assertEquals(3, asked)
    }

    @Test
    fun `a new level gets belts, terrain, pins and areas on the canvas`() {
        session.create(LevelCollection, "paint-shop")
        val newPath = LevelCollection.find(session.document, "paint-shop")!!.shopAssetPath
        val opened = AssetSelection.Blueprint(newPath)
        bus.select(opened)
        fun shop() = session.document.blueprints.getValue(newPath)
        val floor = shop().floor

        canvas.tool = ShopTool.DRAW_BELT
        drag(tile(floor.x, floor.y + 1), tile(floor.x + 5, floor.y + 1))
        canvas.tool = ShopTool.PAINT_TERRAIN
        drag(tile(floor.x, floor.y), tile(floor.x + 2, floor.y + 2))
        canvas.tool = ShopTool.PIN_TILE
        click(tile(floor.x + 1, floor.y + 1))
        canvas.tool = ShopTool.PIN_WALL
        click(tile(floor.x + 1, floor.maxY + 1))
        canvas.tool = ShopTool.AREAS
        canvas.area = ShopArea.CAMERA_LIMIT
        val limit = shop().camera.limit
        drag(tile(limit.maxX, limit.y + 1), tile(limit.maxX + 1, limit.y + 1))

        assertEquals(listOf("belt-a", "belt"), shop().conveyorBelts.map { it.id })
        assertEquals(1, shop().scenery.regions.size)
        assertEquals(1, shop().scenery.tilePins.size)
        assertEquals(1, shop().scenery.wallPins.size)
        assertEquals(limit.width + 1, shop().camera.limit.width)
        val errors = ValidatorRegistry.validate(opened, ValidationContext(session.document, root, opened))
            .filter { it.severity == Severity.ERROR }
        assertEquals(emptyList(), errors)
    }
}
