package com.faultory.editor.ui.map

import com.faultory.core.factorymap.RouteStop
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.core.factorymap.unplacedAreas
import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.model.RouteCollection
import com.faultory.editor.model.SceneryKind
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.SelectionBus
import com.faultory.editor.ui.tree.SelectionHold
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MapCanvasControllerTest {
    private lateinit var root: Path
    private lateinit var session: EditorSession
    private lateinit var canvas: MapCanvasController
    private val bus = SelectionBus
    private val map get() = session.document.factoryMap
    private val levelIds get() = session.document.levelCatalog.levels.map { it.id }

    @BeforeTest
    fun setUp() {
        bus.reset()
        root = EditorFixtures.copyToTempDir("map-canvas-")
        session = EditorSession(AssetRepository(root), bus)
        canvas = MapCanvasController(session, bus)
        bus.select(AssetSelection.MapRoot)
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

    private fun drawRoute(vararg points: TileCoordinate): AssetSelection.MapElement {
        canvas.tool = MapTool.DRAW_PATH
        points.forEach(::click)
        return bus.current as AssetSelection.MapElement
    }

    private fun route(selection: AssetSelection.MapElement) =
        assertNotNull(RouteCollection.find(session.document, selection.id))

    private fun placeBuilding(): String {
        val levelId = levelIds.first()
        val area = map.unplacedAreas(levelIds).getValue(levelId)
        drag(tile(area.x, area.y), tile(area.x + 10, area.y + 10))
        return levelId
    }

    @Test
    fun `dragging an unplaced level's rectangle creates its building`() {
        val levelId = levelIds.first()
        val area = map.unplacedAreas(levelIds).getValue(levelId)
        val before = session.document

        drag(tile(area.x + 1, area.y), tile(area.x + 3, area.y + 4), tile(area.x + 5, area.y + 6))

        val building = map.buildings.single { it.levelId == levelId }
        assertEquals(area.copy(x = area.x + 4, y = area.y + 6), building.area)
        assertEquals(AssetSelection.MapElement(MapElementKind.BUILDING, building.id), bus.current)
        session.undo()
        assertEquals(before, session.document)
        assertFalse(session.history.canUndo)
    }

    @Test
    fun `undo or delete during an unplaced rectangle drag ends the building's drag`() {
        val area = map.unplacedAreas(levelIds).values.first()
        val before = session.document

        for (remove in listOf(session::undo, canvas::delete)) {
            canvas.press(tile(area.x, area.y))
            canvas.drag(tile(area.x + 2, area.y + 2))
            remove()
            canvas.drag(tile(area.x + 4, area.y + 4))
            canvas.release()

            assertEquals(before, session.document)
        }
    }

    @Test
    fun `clicking an unplaced rectangle changes nothing`() {
        val area = map.unplacedAreas(levelIds).values.first()

        click(tile(area.x, area.y))

        assertFalse(session.isDirty)
        assertNotNull(canvas.message)
    }

    @Test
    fun `undo reverts a building move in one step and keeps it selected`() {
        val levelId = placeBuilding()
        val placed = session.document
        val area = map.buildings.single { it.levelId == levelId }.area
        val selected = bus.current

        drag(tile(area.x + 1, area.y + 1), tile(area.x + 2, area.y + 1), tile(area.x + 3, area.y + 2))

        assertEquals(area.copy(x = area.x + 2, y = area.y + 1), map.buildings.single { it.levelId == levelId }.area)
        session.undo()
        assertEquals(placed, session.document)
        assertEquals(selected, bus.current)
    }

    @Test
    fun `every edit announces the selection so the inspector redraws`() {
        val levelId = placeBuilding()
        val area = map.buildings.single { it.levelId == levelId }.area
        var announced = 0
        canvas.press(tile(area.x, area.y))
        bus.addListener { announced++ }

        canvas.drag(tile(area.x + 1, area.y))
        canvas.drag(tile(area.x + 1, area.y))
        canvas.drag(tile(area.x + 2, area.y))
        canvas.release()

        assertEquals(2, announced)
    }

    @Test
    fun `resize drags the grabbed corner and never below one tile`() {
        val levelId = placeBuilding()
        val area = map.buildings.single { it.levelId == levelId }.area
        canvas.tool = MapTool.RESIZE

        drag(tile(area.maxX, area.maxY), tile(area.maxX + 2, area.maxY + 1))
        val grown = map.buildings.single { it.levelId == levelId }.area
        assertEquals(TileRect(area.x, area.y, area.width + 2, area.height + 1), grown)

        drag(tile(grown.x, grown.y), tile(grown.maxX + 5, grown.maxY + 5))
        assertEquals(TileRect(grown.maxX, grown.maxY, 1, 1), map.buildings.single { it.levelId == levelId }.area)
    }

    @Test
    fun `clicks draw a new route and a drag moves one of its points`() {
        val selection = drawRoute(tile(2, 20), tile(8, 20), tile(8, 25))
        assertEquals(MapElementKind.ROUTE, selection.kind)
        assertEquals(listOf(tile(2, 20), tile(8, 20), tile(8, 25)), route(selection).path)
        val drawn = session.document

        drag(tile(8, 20), tile(9, 20), tile(10, 21))

        assertEquals(tile(10, 21), route(selection).path[1])
        session.undo()
        assertEquals(drawn, session.document)
    }

    @Test
    fun `adding and removing a path point keeps route stops on their tiles`() {
        val selection = drawRoute(tile(2, 20), tile(8, 20))
        session.update(RouteCollection, selection.id, route(selection).copy(stops = listOf(RouteStop(pathIndex = 1))))

        click(tile(5, 20))

        assertEquals(listOf(tile(2, 20), tile(5, 20), tile(8, 20)), route(selection).path)
        assertEquals(2, route(selection).stops.single().pathIndex)

        canvas.delete()

        assertEquals(listOf(tile(2, 20), tile(8, 20)), route(selection).path)
        assertEquals(1, route(selection).stops.single().pathIndex)
    }

    @Test
    fun `a secondary click removes a point and refuses one with a stop`() {
        val selection = drawRoute(tile(2, 20), tile(8, 20), tile(8, 25))
        session.update(RouteCollection, selection.id, route(selection).copy(stops = listOf(RouteStop(pathIndex = 1))))

        canvas.secondaryClick(tile(8, 20))

        assertEquals(3, route(selection).path.size)
        assertNotNull(canvas.message)

        canvas.secondaryClick(tile(8, 25))

        assertEquals(listOf(tile(2, 20), tile(8, 20)), route(selection).path)
    }

    @Test
    fun `dragging a path by its line moves all of it`() {
        val selection = drawRoute(tile(2, 20), tile(8, 20))
        canvas.tool = MapTool.SELECT

        drag(tile(4, 20), tile(5, 22))

        assertEquals(listOf(tile(3, 22), tile(9, 22)), route(selection).path)
    }

    @Test
    fun `delete removes the selected element`() {
        drawRoute(tile(2, 20), tile(8, 20))
        canvas.tool = MapTool.SELECT
        click(tile(4, 20))

        canvas.delete()

        assertTrue(map.routes.isEmpty())
        assertEquals(AssetSelection.MapRoot, bus.current)
    }

    @Test
    fun `placing a prop creates it on the tile, in one step`() {
        canvas.tool = MapTool.PLACE_PROP
        val before = session.document

        drag(tile(2, 20), tile(3, 21))

        assertEquals(tile(3, 21), map.props.single().position)
        session.undo()
        assertEquals(before, session.document)
    }

    @Test
    fun `painting adds one terrain region and a secondary click removes it`() {
        canvas.tool = MapTool.PAINT_TERRAIN
        val painted = canvas.terrainChoices().last()
        canvas.terrain = painted

        drag(tile(5, 8), tile(3, 6), tile(2, 5))

        val region = map.scenery.regions.single()
        assertEquals(TileRect(2, 5, 4, 4), region.area)
        assertEquals(painted, region.terrain)

        canvas.secondaryClick(tile(3, 6))

        assertTrue(map.scenery.regions.isEmpty())
    }

    @Test
    fun `the paint tool follows the terrain catalog`() {
        canvas.tool = MapTool.PAINT_TERRAIN
        canvas.terrain = canvas.terrainChoices().last()
        val removed = checkNotNull(canvas.terrain)

        session.delete(SceneryKind.TERRAIN.collection.selectionOf(removed))
        drag(tile(2, 5))

        assertFalse(removed in canvas.terrainChoices())
        assertEquals(canvas.terrainChoices().first(), map.scenery.regions.single().terrain)
        session.undo()
        session.undo()
        assertTrue(removed in canvas.terrainChoices())
    }

    @Test
    fun `the grounds and camera areas move by their inside and resize by their border`() {
        canvas.tool = MapTool.AREAS
        val grounds = map.grounds

        drag(tile(grounds.maxX, 10), tile(grounds.maxX + 3, 10))
        assertEquals(grounds.copy(width = grounds.width + 3), map.grounds)

        canvas.area = MapArea.CAMERA_LIMIT
        val limit = map.camera.limit
        drag(tile(limit.x + 5, limit.y + 5), tile(limit.x + 6, limit.y + 7))
        assertEquals(limit.copy(x = limit.x + 1, y = limit.y + 2), map.camera.limit)
    }

    @Test
    fun `while the form holds an invalid value the canvas only asks`() {
        var asked = 0
        bus.hold = object : SelectionHold {
            override val isHolding = true
            override fun ask(proceed: () -> Unit, stay: () -> Unit) {
                asked++
                stay()
            }

            override fun discard() = Unit
        }
        val before = session.document
        canvas.tool = MapTool.PLACE_PROP

        assertFalse(canvas.press(tile(1, 1)))
        canvas.secondaryClick(tile(1, 1))
        canvas.delete()

        assertEquals(3, asked)
        assertEquals(before, session.document)
    }
}
