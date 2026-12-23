package com.faultory.editor.model

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.factorymap.MapBuilding
import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.ScenerySpec
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.editor.repository.AssetPaths
import com.faultory.editor.ui.tree.AssetSelection

/** The levels. A new one comes with its own blueprint and map building. */
object LevelCollection : CatalogCollection<LevelDefinition>("level", "Levels") {
    override fun entries(document: EditorDocument) = document.levelCatalog.levels

    override fun store(document: EditorDocument, entries: List<LevelDefinition>) =
        document.copy(levelCatalog = document.levelCatalog.copy(levels = entries))

    override fun idOf(entry: LevelDefinition) = entry.id

    override fun withId(entry: LevelDefinition, id: String) = entry.copy(id = id)

    override fun selectionOf(id: String): AssetSelection = AssetSelection.Level(id)

    override fun blank(document: EditorDocument, id: String) = LevelDefinition(
        id = id,
        shopAssetPath = AssetPaths.blueprint(id),
        starThresholds = LevelStarThresholds(ONE_STAR, TWO_STARS, THREE_STARS),
        availableWorkerIds = emptyList(),
        availableMachineIds = emptyList(),
        startingCash = STARTING_CASH,
    )

    override fun refusal(document: EditorDocument, id: String): CreateResult? =
        refusal(document, id, BUILDING_WIDTH, BUILDING_HEIGHT)

    /**
     * Why no level, blueprint and building named after [id] can be added, with a building of
     * [width] by [height] tiles; null when they can. The caller checks the level ids.
     */
    fun refusal(document: EditorDocument, id: String, width: Int, height: Int): CreateResult? {
        if (id.any { it in PATH_CHARACTERS }) {
            return CreateResult.InvalidId("A level id names a file, so it cannot hold any of $PATH_CHARACTERS")
        }
        // Ignoring case, because the file system may.
        val path = AssetPaths.blueprint(id)
        val buildingIds = BuildingCollection.ids(document)
        return when {
            document.blueprints.keys.any { it.equals(path, ignoreCase = true) } ->
                CreateResult.Collision("Blueprint at '$path' already exists")
            document.blueprints.values.any { it.id == id } ->
                CreateResult.Collision("Blueprint id '$id' already exists")
            id in buildingIds || buildingIdOf(id) in buildingIds ->
                CreateResult.Collision("A building with the id '$id' or '${buildingIdOf(id)}' already exists")
            document.factoryMap.freeBuildingArea(width, height) == null -> CreateResult.Refused(GROUNDS_FULL)
            else -> null
        }
    }

    override fun create(document: EditorDocument, id: String): EditorDocument {
        val level = blank(document, id)
        val area = checkNotNull(document.factoryMap.freeBuildingArea(BUILDING_WIDTH, BUILDING_HEIGHT))
        return addWithShop(document, level, blueprint(document, id), area)
    }

    /** Adds [level], [blueprint] at the level's path and the level's building on [area]. */
    fun addWithShop(
        document: EditorDocument,
        level: LevelDefinition,
        blueprint: ShopBlueprint,
        area: TileRect,
    ): EditorDocument {
        val withLevel = add(document, level)
        val withShop = withLevel.copy(blueprints = withLevel.blueprints + (level.shopAssetPath to blueprint))
        return BuildingCollection.add(withShop, building(buildingIdOf(level.id), level.id, area))
    }

    /** The building of level [levelId], with the skin that its name calls for. */
    fun building(id: String, levelId: String, area: TileRect) =
        MapBuilding(id = id, levelId = levelId, area = area, skin = "building_${levelId.replace('-', '_')}")

    fun buildingIdOf(levelId: String): String = "$levelId-building"

    /** The default floor, with one belt straight across it to the shipping edge. */
    private fun blueprint(document: EditorDocument, id: String): ShopBlueprint {
        val floor = ShopBlueprint.defaultFloor
        val row = floor.y + floor.height / 2
        return ShopBlueprint(
            id = id,
            qualityThresholdPercent = QUALITY_PERCENT,
            shiftLengthSeconds = SHIFT_SECONDS,
            scenery = scenery(document),
            conveyorBelts = listOf(
                ConveyorBelt("belt-a", listOf(TileCoordinate(floor.x + 1, row), TileCoordinate(floor.maxX, row))),
            ),
        )
    }

    /** The terrains of a shop that is there, else the first of the catalog. */
    private fun scenery(document: EditorDocument): ScenerySpec {
        val terrains = document.terrainCatalog.terrains.map { it.id }
        val used = document.blueprints.values.map { it.scenery }
            .firstOrNull { it.floorTerrain in terrains && it.outsideTerrain in terrains }
        val floor = used?.floorTerrain ?: terrains.firstOrNull().orEmpty()
        val outside = used?.outsideTerrain ?: terrains.getOrNull(1) ?: floor
        return ScenerySpec(floorTerrain = floor, outsideTerrain = outside)
    }

    private const val PATH_CHARACTERS = "/\\:*?\"<>|"
    private const val ONE_STAR = 10
    private const val TWO_STARS = 20
    private const val THREE_STARS = 30
    private const val STARTING_CASH = 500
    private const val QUALITY_PERCENT = 90f
    private const val SHIFT_SECONDS = 90f
}
