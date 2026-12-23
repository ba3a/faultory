package com.faultory.editor.model

import com.faultory.core.content.TileCorners
import com.faultory.core.shop.ScenerySpec
import com.faultory.editor.ui.tree.AssetSelection

/**
 * Everything that points at a scenery entry, and how a rename or delete of one cascades: terrains
 * are named by tile corners and by the terrain fields of every blueprint and of the factory map,
 * tiles and wall pieces by blueprint pins, styles by a blueprint's `styleId`. [IdRenamer],
 * [IdDeleter] and [ReferenceIndex] all go through here, so the three can never disagree about what a
 * reference is.
 */
class SceneryReferences(private val document: EditorDocument) {

    fun referencesTo(kind: SceneryKind, id: String): List<Reference> = when (kind) {
        SceneryKind.TERRAIN -> tileCornerReferences(id) + specReferences(id) { spec, terrain ->
            buildList {
                if (spec.floorTerrain == terrain) add("scenery.floorTerrain")
                if (spec.outsideTerrain == terrain) add("scenery.outsideTerrain")
                spec.regions.forEachIndexed { index, region ->
                    if (region.terrain == terrain) add("scenery.regions[$index].terrain")
                }
                spec.patches.forEachIndexed { index, patch ->
                    if (patch.terrain == terrain) add("scenery.patches[$index].terrain")
                }
            }
        }
        SceneryKind.TILE -> specReferences(id) { spec, tile ->
            spec.tilePins.indices.filter { spec.tilePins[it].tileId == tile }.map { "scenery.tilePins[$it]" }
        }
        SceneryKind.WALL -> specReferences(id) { spec, wall ->
            spec.wallPins.indices.filter { spec.wallPins[it].wallId == wall }.map { "scenery.wallPins[$it]" }
        }
        SceneryKind.STYLE -> specReferences(id) { spec, style ->
            if (spec.styleId == style) listOf("scenery.styleId") else emptyList()
        }
    }

    /** Rewrites every reference to [oldId] so it names [newId] instead. */
    fun rename(kind: SceneryKind, oldId: String, newId: String): EditorDocument {
        val swap = { value: String -> if (value == oldId) newId else value }
        return when (kind) {
            SceneryKind.TERRAIN -> document.rewriteTileCorners(swap).rewriteSpecs { spec ->
                    spec.copy(
                        floorTerrain = swap(spec.floorTerrain),
                        outsideTerrain = swap(spec.outsideTerrain),
                        regions = spec.regions.map { it.copy(terrain = swap(it.terrain)) },
                        patches = spec.patches.map { it.copy(terrain = swap(it.terrain)) }
                    )
            }
            SceneryKind.TILE -> document.rewriteSpecs { spec ->
                spec.copy(tilePins = spec.tilePins.map { it.copy(tileId = swap(it.tileId)) })
            }
            SceneryKind.WALL -> document.rewriteSpecs { spec ->
                spec.copy(wallPins = spec.wallPins.map { it.copy(wallId = swap(it.wallId)) })
            }
            SceneryKind.STYLE -> document.rewriteSpecs { spec -> spec.copy(styleId = spec.styleId?.let(swap)) }
        }
    }

    /**
     * Removes every reference to [id] that can go - the regions and patches a deleted terrain
     * painted, the pins of a deleted tile or wall piece - and blanks the rest (a blueprint's floor
     * and outside terrain, tile corners, a style id), which the validators then flag for a new
     * choice rather than the editor guessing one.
     */
    fun delete(kind: SceneryKind, id: String): EditorDocument = when (kind) {
        SceneryKind.TERRAIN -> document
            .rewriteTileCorners { if (it == id) "" else it }
            .rewriteSpecs { spec ->
                spec.copy(
                    floorTerrain = spec.floorTerrain.takeUnless { it == id }.orEmpty(),
                    outsideTerrain = spec.outsideTerrain.takeUnless { it == id }.orEmpty(),
                    regions = spec.regions.filterNot { it.terrain == id },
                    patches = spec.patches.filterNot { it.terrain == id }
                )
            }
        SceneryKind.TILE -> document.rewriteSpecs { spec ->
            spec.copy(tilePins = spec.tilePins.filterNot { it.tileId == id })
        }
        SceneryKind.WALL -> document.rewriteSpecs { spec ->
            spec.copy(wallPins = spec.wallPins.filterNot { it.wallId == id })
        }
        SceneryKind.STYLE -> document.rewriteSpecs { spec ->
            spec.copy(styleId = spec.styleId.takeUnless { it == id })
        }
    }

    private fun tileCornerReferences(terrain: String): List<Reference> =
        document.tileCatalog.tiles.filter { terrain in it.corners.terrainIds() }.map { tile ->
            Reference(
                source = AssetSelection.Scenery(SceneryKind.TILE, tile.id),
                field = "corners",
                description = "Tile '${tile.id}' has a corner of this terrain",
            )
        }

    private fun specReferences(id: String, fieldsOf: (ScenerySpec, String) -> List<String>): List<Reference> =
        fieldsOf(document.factoryMap.scenery, id).map { field ->
            Reference(AssetSelection.MapRoot, field, "The factory map uses it in $field")
        } + document.blueprints.flatMap { (path, blueprint) ->
            fieldsOf(blueprint.scenery, id).map { field ->
                Reference(
                    source = AssetSelection.Blueprint(path),
                    field = field,
                    description = "Blueprint '${blueprint.id}' uses it in $field",
                )
            }
        }

    private fun EditorDocument.rewriteTileCorners(rewrite: (String) -> String): EditorDocument {
        val tiles = tileCatalog.tiles.map { tile ->
            val corners = with(tile.corners) {
                TileCorners(rewrite(northWest), rewrite(northEast), rewrite(southEast), rewrite(southWest))
            }
            if (corners == tile.corners) tile else tile.copy(corners = corners)
        }
        return copy(tileCatalog = tileCatalog.copy(tiles = tiles))
    }

    private fun EditorDocument.rewriteSpecs(rewrite: (ScenerySpec) -> ScenerySpec): EditorDocument = copy(
        factoryMap = factoryMap.copy(scenery = rewrite(factoryMap.scenery)),
        blueprints = blueprints.mapValues { (_, blueprint) ->
            val scenery = rewrite(blueprint.scenery)
            if (scenery == blueprint.scenery) blueprint else blueprint.copy(scenery = scenery)
        }
    )
}
