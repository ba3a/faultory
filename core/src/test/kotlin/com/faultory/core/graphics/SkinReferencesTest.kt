package com.faultory.core.graphics

import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.ShopCatalog
import com.faultory.core.content.ProductDefinition
import com.faultory.core.content.TileCatalog
import com.faultory.core.content.TileCorners
import com.faultory.core.content.TileDefinition
import com.faultory.core.content.WallCatalog
import com.faultory.core.content.WallDefinition
import com.faultory.core.content.WallSegment
import com.faultory.core.content.WorkerProfile
import com.faultory.core.assets.AssetPaths
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapActor
import com.faultory.core.factorymap.MapActorKind
import com.faultory.core.factorymap.MapBelt
import com.faultory.core.factorymap.MapBuilding
import com.faultory.core.factorymap.MapProp
import com.faultory.core.factorymap.MapSize
import com.faultory.core.theme.UiTheme
import com.faultory.core.theme.skinIds
import com.faultory.core.shop.CameraFraming
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.core.scenery.SceneryContent
import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.ScenerySpec
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.TilePin
import kotlin.test.Test
import kotlin.test.assertEquals

class SkinReferencesTest {
    @Test
    fun `referencedSkinIds returns deduped sorted ids from workers machines and products`() {
        val catalog = ShopCatalog(
            workers = listOf(
                worker("a", "worker_alpha"),
                worker("b", "worker_beta"),
                worker("c", "worker_alpha")
            ),
            machines = listOf(
                machine("m1", "machine_zeta"),
                machine("m2", "machine_alpha")
            ),
            products = listOf(product("p1", "product_wheel"), product("p2", "product_wheel"))
        )

        val ids = SkinReferences.referencedSkinIds(catalog)

        assertEquals(
            listOf("machine_alpha", "machine_zeta", "product_wheel", "worker_alpha", "worker_beta"),
            ids
        )
    }

    @Test
    fun `referencedSkinIds drops blank skin fields`() {
        val catalog = ShopCatalog(
            workers = listOf(worker("a", ""), worker("b", "   "), worker("c", "worker_x")),
            machines = listOf(machine("m1", "")),
            products = listOf(product("p1", ""))
        )

        assertEquals(listOf("worker_x"), SkinReferences.referencedSkinIds(catalog))
    }

    @Test
    fun `referencedSkinIds is empty when catalog has no workers or machines`() {
        val catalog = ShopCatalog(workers = emptyList(), machines = emptyList(), products = emptyList())
        assertEquals(emptyList(), SkinReferences.referencedSkinIds(catalog))
    }

    @Test
    fun `referencedBeltSkinIds falls back to the default skin and honours overrides`() {
        val blueprint = blueprint(belt("belt-a", null), belt("belt-b", "belt_brass"), belt("belt-c", "  "))

        assertEquals(
            listOf("belt_brass", AssetPaths.defaultBeltSkin),
            SkinReferences.referencedBeltSkinIds(blueprint)
        )
    }

    @Test
    fun `referencedBeltSkinIds is empty when a blueprint has no belts`() {
        assertEquals(emptyList(), SkinReferences.referencedBeltSkinIds(blueprint()))
    }

    @Test
    fun `scenery skins are the tiles the blueprint's terrains can use, every wall piece, and pins`() {
        val scenery = SceneryContent(
            tiles = TileCatalog(
                listOf(
                    tile("floor_full", "floor", "floor", "floor", "floor"),
                    tile("floor_grass", "grass", "grass", "floor", "floor"),
                    tile("lava_full", "lava", "lava", "lava", "lava"),
                    tile("pinned_lava", "lava", "lava", "lava", "lava")
                )
            ),
            walls = WallCatalog(listOf(WallDefinition("brick", "wall_brick", WallSegment.FAR)))
        )
        val blueprint = blueprint(belt("belt-a", null)).copy(
            scenery = ScenerySpec(
                floorTerrain = "floor",
                outsideTerrain = "grass",
                tilePins = listOf(TilePin(0, 0, "pinned_lava"))
            )
        )

        assertEquals(
            listOf("tile_floor_full", "tile_floor_grass", "tile_pinned_lava", "wall_brick"),
            SkinReferences.referencedScenerySkinIds(blueprint.scenery, scenery)
        )
        assertEquals(
            listOf(AssetPaths.defaultBeltSkin, "tile_floor_full", "tile_floor_grass", "tile_pinned_lava", "wall_brick"),
            SkinReferences.referencedLevelSkinIds(blueprint, scenery)
        )
    }

    @Test
    fun `the map's skins cover buildings, actors, belts with their default, and props`() {
        val map = FactoryMap(
            grounds = TileRect(0, 0, 10, 10),
            camera = CameraFraming(rest = TileRect(0, 0, 10, 10), limit = TileRect(0, 0, 10, 10)),
            buildings = listOf(MapBuilding("b", "a", TileRect(1, 1, 2, 2), "building_a")),
            belts = listOf(
                MapBelt("plain", "a", "b", emptyList()),
                MapBelt("brass", "a", "c", emptyList(), skin = "belt_brass")
            ),
            actors = listOf(
                MapActor("van", MapActorKind.VEHICLE, "actor_van", 1f, MapSize(1f, 1f), "#808080")
            ),
            props = listOf(MapProp("tree", TileCoordinate(5, 5), MapSize(1f, 1f), "prop_tree", "#808080"))
        )

        assertEquals(
            listOf("actor_van", "belt_brass", "building_a", AssetPaths.defaultBeltSkin, "prop_tree").sorted(),
            SkinReferences.referencedMapSkinIds(map, SceneryContent())
        )
    }

    @Test
    fun `the interface's skins and atlases are those its slots name`() {
        val art = UiTheme.Art(
            panel = UiTheme.NinePatch("ui_panel"),
            button = UiTheme.NinePatch(""),
            star = UiTheme.Stretched("ui_star"),
            lock = UiTheme.Stretched("ui_star")
        )
        val definitions = mapOf("ui_star" to SkinDefinition("textures/ui.atlas", emptyMap()))

        val ids = art.skinIds()
        assertEquals(listOf("ui_panel", "ui_star"), ids)
        assertEquals(listOf("textures/ui.atlas"), SkinReferences.atlasPathsFor(ids, definitions::get))
    }

    @Test
    fun `the map's atlases are those of its buildings, actors, belts and props`() {
        val map = FactoryMap(
            grounds = TileRect(0, 0, 10, 10),
            camera = CameraFraming(rest = TileRect(0, 0, 10, 10), limit = TileRect(0, 0, 10, 10)),
            buildings = listOf(MapBuilding("b", "a", TileRect(1, 1, 2, 2), "building_a")),
            belts = listOf(MapBelt("brass", "a", "c", emptyList(), skin = "belt_brass")),
            actors = listOf(
                MapActor("van", MapActorKind.VEHICLE, "actor_van", 1f, MapSize(1f, 1f), "#808080")
            ),
            props = listOf(MapProp("tree", TileCoordinate(5, 5), MapSize(1f, 1f), "prop_tree", "#808080"))
        )
        val definitions = listOf("building_a", "belt_brass", "actor_van", "prop_tree")
            .associateWith { SkinDefinition(atlas = "$it.atlas", actions = emptyMap()) }

        assertEquals(
            listOf("actor_van.atlas", "belt_brass.atlas", "building_a.atlas", "prop_tree.atlas"),
            SkinReferences.referencedAtlasPaths(map, SceneryContent(), definitions::get)
        )
    }

    private fun tile(id: String, nw: String, ne: String, se: String, sw: String) =
        TileDefinition(id = id, skin = "tile_$id", corners = TileCorners(nw, ne, se, sw))

    private fun belt(id: String, skin: String?): ConveyorBelt = ConveyorBelt(
        id = id,
        checkpoints = listOf(TileCoordinate(5, 5), TileCoordinate(7, 5)),
        skin = skin
    )

    private fun blueprint(vararg belts: ConveyorBelt): ShopBlueprint = ShopBlueprint(
        id = "test",
        qualityThresholdPercent = 90f,
        shiftLengthSeconds = 60f,
        conveyorBelts = belts.toList()
    )

    private fun product(id: String, skin: String): ProductDefinition = ProductDefinition(
        id = id,
        saleValue = 1,
        skin = skin
    )

    private fun worker(id: String, skin: String): WorkerProfile = WorkerProfile(
        id = id,
        level = 1,
        hireCost = 0,
        walkSpeed = 1f,
        skin = skin,
        roleProfiles = emptyList()
    )

    private fun machine(id: String, skin: String): MachineSpec = MachineSpec(
        id = id,
        level = 1,
        type = MachineType.QA,
        manuality = Manuality.AUTOMATIC,
        skin = skin,
        installCost = 0,
        operationDurationSeconds = 1f
    )
}
