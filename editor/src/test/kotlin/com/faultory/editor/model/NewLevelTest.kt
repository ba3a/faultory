package com.faultory.editor.model

import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapBuilding
import com.faultory.core.factorymap.MapProp
import com.faultory.core.headless.HeadlessGame
import com.faultory.core.shop.TileRect
import com.faultory.core.shop.tilesThrough
import com.faultory.editor.EditorFixtures
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.TreeNodeFactories
import com.faultory.editor.validation.Severity
import com.faultory.editor.validation.ValidationContext
import com.faultory.editor.validation.ValidatorRegistry
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NewLevelTest {
    private lateinit var tempRoot: Path
    private lateinit var session: EditorSession
    private val document: EditorDocument get() = session.document
    private val original get() = document.levelCatalog.levels.first { it.id == "wheel-works" }

    @BeforeTest
    fun setUp() {
        tempRoot = EditorFixtures.copyToTempDir("new-level-")
        session = EditorSession(AssetRepository(tempRoot))
    }

    @AfterTest
    fun tearDown() {
        EditorFixtures.projectOf(tempRoot).toFile().deleteRecursively()
    }

    @Test
    fun `a new level comes with a blueprint and a building, and one undo removes all three`() {
        val before = document

        val result = session.create(LevelCollection, "paint-shop")

        assertEquals(CreateResult.Success(AssetSelection.Level("paint-shop")), result)
        val level = LevelCollection.find(document, "paint-shop")!!
        assertEquals("shops/paint-shop.json", level.shopAssetPath)
        assertEquals("paint-shop", document.blueprints.getValue(level.shopAssetPath).id)
        val building = document.factoryMap.buildings.single()
        assertEquals("paint-shop-building", building.id)
        assertEquals("paint-shop", building.levelId)
        assertEquals("building_paint_shop", building.skin)
        val stars = level.starThresholds
        assertTrue(0 < stars.oneStar && stars.oneStar < stars.twoStar && stars.twoStar < stars.threeStar)

        session.undo()

        assertEquals(before, document)
    }

    @Test
    fun `a new level and its blueprint validate without errors`() {
        session.create(LevelCollection, "paint-shop")

        listOf(AssetSelection.Level("paint-shop"), AssetSelection.Blueprint("shops/paint-shop.json"))
            .forEach { selection ->
                val context = ValidationContext(document, tempRoot, selection)
                val errors = ValidatorRegistry.validate(selection, context).filter { it.severity == Severity.ERROR }
                assertEquals(emptyList(), errors, selection.toString())
            }
    }

    @Test
    fun `a new level loads from disk and runs headless`() {
        session.create(LevelCollection, "paint-shop")
        session.save()

        val level = HeadlessGame(FileSystemContentSource(tempRoot).load()).openLevel("paint-shop")
        level.runToShiftEnd()

        assertTrue(level.isShiftEnded)
    }

    @Test
    fun `a taken or unusable id changes nothing`() {
        session.create(BuildingCollection, "hall")
        session.create(BuildingCollection, "annex-building")
        session.duplicate(AssetSelection.Blueprint(original.shopAssetPath), "spare")
        val before = document

        assertIs<CreateResult.InvalidId>(session.create(LevelCollection, " "))
        assertIs<CreateResult.InvalidId>(session.create(LevelCollection, "../paint"))
        listOf("wheel-works", "Wheel-Works", "spare", "hall", "annex").forEach { id ->
            assertIs<CreateResult.Collision>(session.create(LevelCollection, id), id)
        }
        listOf("spare", "hall", "annex").forEach { id ->
            val result = session.duplicate(AssetSelection.Level("wheel-works"), id)
            assertIs<DuplicateResult.Collision>(result, id)
        }
        assertEquals(before, document)
    }

    @Test
    fun `full grounds refuse a new level and a new building`() {
        val grounds = document.factoryMap.grounds
        session.edit {
            val wall = MapBuilding("wall", "wheel-works", grounds, "building_wall")
            BuildingCollection.add(it, wall)
        }
        val before = document

        assertIs<CreateResult.Refused>(session.create(LevelCollection, "paint-shop"))
        assertIs<CreateResult.Refused>(session.create(BuildingCollection, "hall"))
        assertIs<DuplicateResult.Refused>(session.duplicate(AssetSelection.Level("wheel-works"), "copy"))
        assertEquals(before, document)
    }

    @Test
    fun `a new building keeps clear of the shipped map`() {
        val shipped = AssetRepository(EditorFixtures.shippedAssets()).load()

        val outcome = AssetCreator(shipped).create(LevelCollection, "paint-shop")

        val map = shipped.factoryMap
        val area = outcome.document.factoryMap.buildings.single { it.levelId == "paint-shop" }.area
        assertClear(map, area)
    }

    private fun assertClear(map: FactoryMap, area: TileRect) {
        assertTrue(map.grounds.encloses(area) && map.camera.limit.encloses(area), "$area is outside")
        assertTrue(map.buildings.none { it.area.overlaps(area) }, "$area overlaps a building")
        val paths = map.belts.map { it.checkpoints } + map.routes.map { it.path }
        assertTrue(paths.none { path -> tilesThrough(path).any { it in area } }, "$area is on a belt or route")
        assertTrue(map.props.none { it.overlaps(area) }, "$area covers a prop")
    }

    private fun MapProp.overlaps(area: TileRect): Boolean =
        position.x < area.x + area.width && position.x + size.width > area.x &&
            position.y < area.y + area.height && position.y + size.height > area.y

    @Test
    fun `a duplicated level has its own shop and building, and no supply links`() {
        session.create(BuildingCollection, "hall")
        session.updateLevel("wheel-works", original.copy(supplyingLevelIds = listOf("wheel-works")))
        val hall = document.factoryMap.buildings.single()
        session.edit { BuildingCollection.replace(it, "hall", hall.copy(area = hall.area.copy(width = 4))) }
        val before = document

        val result = session.duplicate(AssetSelection.Level("wheel-works"), "paint-shop")

        assertEquals(DuplicateResult.Success(AssetSelection.Level("paint-shop")), result)
        val copy = LevelCollection.find(document, "paint-shop")!!
        assertEquals("shops/paint-shop.json", copy.shopAssetPath)
        assertEquals(emptyList(), copy.supplyingLevelIds)
        val building = document.factoryMap.buildings.single { it.levelId == "paint-shop" }
        assertEquals(4, building.area.width)
        assertEquals(hall.area.height, building.area.height)
        assertEquals("building_paint_shop", building.skin)
        assertEquals(emptyList(), building.stages)
        assertFalse(building.area.overlaps(document.factoryMap.buildings.first().area))

        val shop = document.blueprints.getValue(copy.shopAssetPath)
        assertEquals("paint-shop", shop.id)
        session.updateBlueprint(copy.shopAssetPath, shop.copy(shiftLengthSeconds = 1f))
        assertEquals(before.blueprints[original.shopAssetPath], document.blueprints[original.shopAssetPath])

        session.undo()
        session.undo()
        assertEquals(before, document)
    }

    @Test
    fun `a blueprint without a level is listed as unused and can be deleted`() {
        assertEquals(emptyList(), TreeNodeFactories.unusedBlueprints(document))
        session.duplicate(AssetSelection.Blueprint(original.shopAssetPath), "spare")

        assertEquals(listOf("shops/spare.json"), TreeNodeFactories.unusedBlueprints(document))
        assertEquals(DeleteResult.Success, session.delete(AssetSelection.Blueprint("shops/spare.json")))

        assertNull(document.blueprints["shops/spare.json"])
        session.undo()
        assertNotNull(document.blueprints["shops/spare.json"])
    }

    @Test
    fun `changing the shop of a level refreshes the tree`() {
        var refreshes = 0
        session.addStructureListener { refreshes++ }

        session.updateLevel("wheel-works", original.copy(startingCash = 5))
        assertEquals(0, refreshes)

        session.updateLevel("wheel-works", original.copy(shopAssetPath = "shops/other.json"))
        assertEquals(1, refreshes)
        assertEquals(listOf("shops/wheel-works.json"), TreeNodeFactories.unusedBlueprints(document))
    }
}
