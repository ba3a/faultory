package com.faultory.editor.model

import com.faultory.core.content.SceneryStyle
import com.faultory.core.content.TerrainDefinition
import com.faultory.core.content.TileCorners
import com.faultory.core.content.TileDefinition
import com.faultory.core.content.WallDefinition
import com.faultory.core.content.WallSegment
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import kotlinx.serialization.KSerializer

/** The four scenery catalogs, each a flat list of entries identified by id. */
enum class SceneryKind(val label: String, val pluralLabel: String) {
    TERRAIN("terrain", "Terrains"),
    TILE("tile", "Tiles"),
    WALL("wall", "Walls"),
    STYLE("style", "Styles");

    val collection: SceneryCollection<*>
        get() = when (this) {
            TERRAIN -> TerrainCollection
            TILE -> TileCollection
            WALL -> WallCollection
            STYLE -> StyleCollection
        }
}

/**
 * One scenery catalog. Beyond [CatalogCollection], it carries its [kind] and a [serializer], which the
 * inspector uses to edit an entry through the reflection form.
 */
abstract class SceneryCollection<T : Any>(
    val kind: SceneryKind,
    val serializer: KSerializer<T>
) : CatalogCollection<T>(kind.label, kind.pluralLabel) {
    override fun selectionOf(id: String): AssetSelection = AssetSelection.Scenery(kind, id)
}

object TerrainCollection : SceneryCollection<TerrainDefinition>(SceneryKind.TERRAIN, TerrainDefinition.serializer()) {
    override fun entries(repository: AssetRepository) = repository.terrainCatalog.terrains

    override fun store(repository: AssetRepository, entries: List<TerrainDefinition>) {
        repository.terrainCatalog = repository.terrainCatalog.copy(terrains = entries)
    }

    override fun idOf(entry: TerrainDefinition) = entry.id

    override fun withId(entry: TerrainDefinition, id: String) = entry.copy(id = id)

    override fun blank(repository: AssetRepository, id: String) = TerrainDefinition(id = id, fallbackColor = "#808080")
}

object TileCollection : SceneryCollection<TileDefinition>(SceneryKind.TILE, TileDefinition.serializer()) {
    override fun entries(repository: AssetRepository) = repository.tileCatalog.tiles

    override fun store(repository: AssetRepository, entries: List<TileDefinition>) {
        repository.tileCatalog = repository.tileCatalog.copy(tiles = entries)
    }

    override fun idOf(entry: TileDefinition) = entry.id

    override fun withId(entry: TileDefinition, id: String) = entry.copy(id = id)

    /** A full tile of the first terrain - valid at once - with a skin named after it, ready for art. */
    override fun blank(repository: AssetRepository, id: String): TileDefinition {
        val terrain = repository.terrainCatalog.terrains.firstOrNull()?.id.orEmpty()
        return TileDefinition(id = id, skin = "tile_$id", corners = TileCorners(terrain, terrain, terrain, terrain))
    }
}

object WallCollection : SceneryCollection<WallDefinition>(SceneryKind.WALL, WallDefinition.serializer()) {
    override fun entries(repository: AssetRepository) = repository.wallCatalog.walls

    override fun store(repository: AssetRepository, entries: List<WallDefinition>) {
        repository.wallCatalog = repository.wallCatalog.copy(walls = entries)
    }

    override fun idOf(entry: WallDefinition) = entry.id

    override fun withId(entry: WallDefinition, id: String) = entry.copy(id = id)

    override fun blank(repository: AssetRepository, id: String) =
        WallDefinition(id = id, skin = "wall_$id", segment = WallSegment.FAR)
}

object StyleCollection : SceneryCollection<SceneryStyle>(SceneryKind.STYLE, SceneryStyle.serializer()) {
    override fun entries(repository: AssetRepository) = repository.sceneryStyleCatalog.styles

    override fun store(repository: AssetRepository, entries: List<SceneryStyle>) {
        repository.sceneryStyleCatalog = repository.sceneryStyleCatalog.copy(styles = entries)
    }

    override fun idOf(entry: SceneryStyle) = entry.id

    override fun withId(entry: SceneryStyle, id: String) = entry.copy(id = id)

    override fun blank(repository: AssetRepository, id: String) = SceneryStyle(id = id)
}
