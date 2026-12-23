package com.faultory.editor.ui.inspector.animations

import com.faultory.core.assets.AssetPaths
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.ProductDefinition
import com.faultory.core.content.ShopCatalog
import com.faultory.core.content.TileCatalog
import com.faultory.core.content.TileCorners
import com.faultory.core.content.TileDefinition
import com.faultory.core.content.WallCatalog
import com.faultory.core.content.WallDefinition
import com.faultory.core.content.WallSegment
import com.faultory.core.content.WorkerProfile
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapActor
import com.faultory.core.factorymap.MapActorKind
import com.faultory.core.factorymap.MapBelt
import com.faultory.core.factorymap.MapBuilding
import com.faultory.core.factorymap.MapProp
import com.faultory.core.factorymap.MapSize
import com.faultory.core.graphics.InteractionCatalog
import com.faultory.core.graphics.InteractionDefinition
import com.faultory.core.graphics.SkinActionCatalog
import com.faultory.core.scenery.SceneryContent
import com.faultory.core.shop.BeltNode
import com.faultory.core.shop.CameraFraming
import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.model.SceneryKind
import com.faultory.editor.ui.tree.AssetSelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnimationTargetsTest {
    private val catalog = ShopCatalog(
        workers = listOf(worker("inspector", "worker_line_inspector")),
        machines = listOf(machine("press", "machine_wheel_press")),
        products = listOf(
            product("wheel", "product_wheel"),
            product("gear", ""),
        ),
    )

    private val blueprints = mapOf(
        "shops/one-belt.json" to blueprint(belt("belt-a", null)),
        "shops/three-belts.json" to blueprint(
            belt("belt-a", null),
            belt("belt-b", "belt_brass"),
            belt("belt-c", "  "),
        ),
    )

    private val map = FactoryMap(
        grounds = TileRect(0, 0, 10, 10),
        camera = CameraFraming(rest = TileRect(0, 0, 10, 10), limit = TileRect(0, 0, 10, 10)),
        buildings = listOf(MapBuilding("wheels-building", "wheel-works", TileRect(1, 1, 2, 2), "building_wheels")),
        belts = listOf(MapBelt("supply", "wheel-works", "unplaced", emptyList())),
        actors = listOf(
            MapActor("guard", MapActorKind.PERSON, "actor_guard", 1f, MapSize(1f, 1f), "#808080"),
            MapActor("van", MapActorKind.VEHICLE, "actor_van", 1f, MapSize(2f, 1f), "#808080"),
        ),
        props = listOf(MapProp("tree", TileCoordinate(5, 5), MapSize(1f, 1f), "prop_tree", "#808080")),
    )

    @Test
    fun `a product offers the full product action set`() {
        val targets = targetsFor(AssetSelection.Product("wheel"))

        assertEquals(1, targets.size)
        assertEquals("product_wheel", targets.single().skinId)
        assertEquals(SkinActionCatalog.product, targets.single().actions)
    }

    @Test
    fun `a product with no skin yet offers nothing to author`() {
        assertTrue(targetsFor(AssetSelection.Product("gear")).isEmpty())
    }

    @Test
    fun `a blueprint offers belt actions under the default skin`() {
        val targets = targetsFor(AssetSelection.Blueprint("shops/one-belt.json"))

        assertEquals(1, targets.size)
        assertEquals(AssetPaths.defaultBeltSkin, targets.single().skinId)
        assertEquals(SkinActionCatalog.belt, targets.single().actions)
    }

    @Test
    fun `belts sharing a skin collapse into one grid and overrides get their own`() {
        val targets = targetsFor(AssetSelection.Blueprint("shops/three-belts.json"))

        assertEquals(
            listOf(AssetPaths.defaultBeltSkin, "belt_brass"),
            targets.map { it.skinId },
        )
        assertEquals("Animations - ${AssetPaths.defaultBeltSkin} (belt-a, belt-c)", targets.first().heading)
    }

    @Test
    fun `workers and machines keep their own action sets`() {
        assertEquals(SkinActionCatalog.worker, targetsFor(AssetSelection.Worker("inspector")).single().actions)
        assertEquals(SkinActionCatalog.machine, targetsFor(AssetSelection.Machine("press")).single().actions)
    }

    @Test
    fun `a worker can author both halves of every authored interaction`() {
        val interactions = InteractionCatalog(
            interactions = listOf(
                InteractionDefinition(
                    id = "hand_off",
                    initiatorAction = "hand_off_give",
                    recipientAction = "hand_off_take",
                    durationSeconds = 0.6f,
                ),
            ),
        )

        val actions = AnimationTargets
            .forSelection(AssetSelection.Worker("inspector"), catalog, blueprints, interactions)
            .single()
            .actions

        assertTrue(actions.containsAll(SkinActionCatalog.worker))
        assertTrue(actions.containsAll(listOf("hand_off_give", "hand_off_take")))
    }

    @Test
    fun `interaction clips do not leak onto machines products or belts`() {
        val interactions = InteractionCatalog(
            interactions = listOf(InteractionDefinition("hand_off", "give", "take", 0.6f)),
        )

        listOf(
            AssetSelection.Machine("press"),
            AssetSelection.Product("wheel"),
            AssetSelection.Blueprint("shops/one-belt.json"),
        ).forEach { selection ->
            val actions = AnimationTargets.forSelection(selection, catalog, blueprints, interactions)
                .single()
                .actions
            assertTrue(actions.none { it == "give" || it == "take" }, "leaked into $selection")
        }
    }

    @Test
    fun `map elements offer the grid of their kind`() {
        fun target(kind: MapElementKind, id: String) = mapTargets(AssetSelection.MapElement(kind, id)).single()

        assertEquals(
            AnimationTarget("building_wheels", SkinActionCatalog.building),
            target(MapElementKind.BUILDING, "wheels-building")
        )
        assertEquals(AnimationTarget("actor_guard", SkinActionCatalog.worker), target(MapElementKind.ACTOR, "guard"))
        assertEquals(AnimationTarget("actor_van", SkinActionCatalog.vehicle), target(MapElementKind.ACTOR, "van"))
        assertEquals(AnimationTarget("prop_tree", SkinActionCatalog.prop), target(MapElementKind.PROP, "tree"))
        val belt = target(MapElementKind.BELT, "supply")
        assertEquals(AssetPaths.defaultBeltSkin, belt.skinId)
        assertEquals(SkinActionCatalog.belt, belt.actions)
    }

    @Test
    fun `a level offers its building's grid`() {
        assertEquals(
            listOf(AnimationTarget("building_wheels", SkinActionCatalog.building)),
            mapTargets(AssetSelection.Level("wheel-works"))
        )
        assertTrue(mapTargets(AssetSelection.Level("unplaced")).isEmpty())
    }

    @Test
    fun `routes meetings and the map itself have no grid`() {
        assertTrue(mapTargets(AssetSelection.MapRoot).isEmpty())
        assertTrue(mapTargets(AssetSelection.MapElement(MapElementKind.ROUTE, "supply")).isEmpty())
        assertTrue(mapTargets(AssetSelection.MapElement(MapElementKind.MEETING, "supply")).isEmpty())
    }

    @Test
    fun `unknown assets and levels offer nothing`() {
        assertTrue(targetsFor(AssetSelection.Product("missing")).isEmpty())
        assertTrue(targetsFor(AssetSelection.Blueprint("shops/missing.json")).isEmpty())
        assertTrue(targetsFor(AssetSelection.Level("wheel-works")).isEmpty())
    }

    @Test
    fun `ground tiles and wall pieces offer their one static frame, terrains and styles nothing`() {
        val scenery = SceneryContent(
            tiles = TileCatalog(listOf(TileDefinition("grass", "tile_grass", TileCorners("g", "g", "g", "g")))),
            walls = WallCatalog(listOf(WallDefinition("brick", "wall_brick", WallSegment.FAR))),
        )
        fun targets(kind: SceneryKind, id: String) =
            AnimationTargets.forSelection(AssetSelection.Scenery(kind, id), catalog, blueprints, scenery = scenery)

        assertEquals(listOf(AnimationTarget("tile_grass", SkinActionCatalog.tile)), targets(SceneryKind.TILE, "grass"))
        assertEquals(listOf(AnimationTarget("wall_brick", SkinActionCatalog.tile)), targets(SceneryKind.WALL, "brick"))
        assertTrue(targets(SceneryKind.TERRAIN, "g").isEmpty())
        assertTrue(targets(SceneryKind.STYLE, "plain").isEmpty())
    }

    private fun mapTargets(selection: AssetSelection) =
        AnimationTargets.forSelection(selection, catalog, blueprints, map = map)

    private fun targetsFor(selection: AssetSelection) =
        AnimationTargets.forSelection(selection, catalog, blueprints)

    private fun belt(id: String, skin: String?) = ConveyorBelt(
        id = id,
        checkpoints = listOf(BeltNode(200f, 200f), BeltNode(280f, 200f)),
        skin = skin,
    )

    private fun blueprint(vararg belts: ConveyorBelt) = ShopBlueprint(
        id = "test",
        displayName = "Test",
        qualityThresholdPercent = 90f,
        shiftLengthSeconds = 60f,
        conveyorBelts = belts.toList(),
        machineSlots = emptyList(),
        workerSpawnPoints = emptyList(),
    )

    private fun product(id: String, skin: String) = ProductDefinition(id = id, saleValue = 1, skin = skin)

    private fun worker(id: String, skin: String) = WorkerProfile(
        id = id,
        level = 1,
        hireCost = 0,
        walkSpeed = 1f,
        skin = skin,
        roleProfiles = emptyList(),
    )

    private fun machine(id: String, skin: String) = MachineSpec(
        id = id,
        level = 1,
        type = MachineType.QA,
        manuality = Manuality.AUTOMATIC,
        skin = skin,
        installCost = 0,
        operationDurationSeconds = 1f,
    )
}
