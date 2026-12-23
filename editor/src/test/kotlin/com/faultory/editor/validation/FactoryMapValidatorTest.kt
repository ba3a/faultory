package com.faultory.editor.validation

import com.faultory.core.content.LevelDefinition
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.CountScope
import com.faultory.core.encounters.NamedCondition
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapActor
import com.faultory.core.factorymap.MapActorKind
import com.faultory.core.factorymap.MapBelt
import com.faultory.core.factorymap.MapBuilding
import com.faultory.core.factorymap.MapMeeting
import com.faultory.core.factorymap.MapProp
import com.faultory.core.factorymap.MapRoute
import com.faultory.core.factorymap.MapSize
import com.faultory.core.factorymap.MeetingRole
import com.faultory.core.factorymap.Rate
import com.faultory.core.factorymap.RouteStop
import com.faultory.core.factorymap.Stage
import com.faultory.core.shop.CameraFraming
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FactoryMapValidatorTest {
    private lateinit var root: Path
    private lateinit var document: EditorDocument

    private val press = MapBuilding("press", "wheel-works", TileRect(2, 10, 5, 4), "s")
    private val coil = MapBuilding("coil", "spring-shop", TileRect(12, 10, 5, 4), "s")
    private val belt = MapBelt(
        "supply",
        "wheel-works",
        "spring-shop",
        listOf(TileCoordinate(7, 12), TileCoordinate(11, 12)),
    )
    private val route = MapRoute(
        id = "walk",
        path = listOf(TileCoordinate(0, 0), TileCoordinate(5, 0)),
        actorIds = listOf("porter"),
        rate = Rate(1f),
        maxActors = 1,
        stops = listOf(RouteStop(pathIndex = 1, meetingId = "dock", role = "loader")),
    )
    private val valid = FactoryMap(
        grounds = TileRect(0, 0, 30, 20),
        camera = CameraFraming(TileRect(0, 0, 30, 20), TileRect(-5, -5, 40, 30)),
        buildings = listOf(press, coil),
        belts = listOf(belt),
        actors = listOf(MapActor("porter", MapActorKind.PERSON, "s", 1f, MapSize(1f, 1f), "#000000")),
        routes = listOf(route),
        meetings = listOf(MapMeeting("dock", listOf(MeetingRole("loader", "idle")), 1f, 1f)),
    )

    @BeforeTest
    fun setUp() {
        root = EditorFixtures.copyToTempDir("factory-map-validator-")
        val loaded = AssetRepository(root).load()
        val first = loaded.levelCatalog.levels.single()
        val second: LevelDefinition = first.copy(id = "spring-shop", supplyingLevelIds = listOf("wheel-works"))
        document = loaded.copy(
            levelCatalog = loaded.levelCatalog.copy(levels = listOf(first, second)),
            factoryMap = valid,
        )
    }

    @AfterTest
    fun tearDown() {
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    @Test
    fun `a belt speed or a return scene time of 0 or less is an error`() {
        val timing = valid.returnScene
        val cases = listOf<Pair<String, (Float) -> FactoryMap>>(
            "beltTilesPerSecond" to { value -> valid.copy(beltTilesPerSecond = value) },
            "returnScene.moveSeconds" to { value -> valid.copy(returnScene = timing.copy(moveSeconds = value)) },
            "returnScene.starSeconds" to { value -> valid.copy(returnScene = timing.copy(starSeconds = value)) },
            "returnScene.beltSeconds" to { value -> valid.copy(returnScene = timing.copy(beltSeconds = value)) },
            "returnScene.unlockSeconds" to { value -> valid.copy(returnScene = timing.copy(unlockSeconds = value)) },
            "returnScene.holdSeconds" to { value -> valid.copy(returnScene = timing.copy(holdSeconds = value)) },
        )
        cases.forEach { (field, withValue) ->
            listOf(0f, -1f, Float.NaN).forEach { value ->
                val issues = FactoryMapIssues.of(document.copy(factoryMap = withValue(value)))
                    .filter { it.issue.fieldName == field }

                assertEquals(1, issues.size, "$field=$value")
                assertEquals(Severity.ERROR, issues.single().issue.severity)
                assertEquals(setOf<AssetSelection>(AssetSelection.MapRoot), issues.single().about)
            }
        }
    }

    @Test
    fun `an action outside the catalog of the actor or element is an error`() {
        val stage = Stage(Condition.Always, action = "fly")

        assertError("stops[0].action", valid.copy(routes = listOf(route.copy(stops = listOf(
            route.stops[0].copy(action = "fly"),
        )))))
        assertError("stages[0].action", valid.copy(routes = listOf(route.copy(stages = listOf(stage)))))
        assertError("stages[0].action", valid.copy(buildings = listOf(press.copy(stages = listOf(stage)), coil)))
        assertError("roles[0].action", valid.copy(
            meetings = listOf(MapMeeting("dock", listOf(MeetingRole("loader", "fly")), 1f, 1f)),
        ))
    }

    @Test
    fun `adding or removing a supplying level without its belt is an error on that level`() {
        val consumer = AssetSelection.Level("spring-shop")
        fun errors(supplying: List<String>): List<String> {
            val levels = document.levelCatalog.levels.map {
                if (it.id == "spring-shop") it.copy(supplyingLevelIds = supplying) else it
            }
            val edited = document.copy(levelCatalog = document.levelCatalog.copy(levels = levels))
            return FactoryMapIssues.about(consumer, edited).filter { it.severity == Severity.ERROR }.map { it.message }
        }

        assertEquals(emptyList(), errors(listOf("wheel-works")))
        assertEquals(1, errors(emptyList()).size, "the belt is left without its link")
        assertEquals(1, errors(listOf("wheel-works", "spring-shop")).size, "the new link has no belt")
    }

    private fun issues(map: FactoryMap, conditions: ConditionLibrary = ConditionLibrary()) =
        FactoryMapIssues.of(document.copy(factoryMap = map, conditionLibrary = conditions)).map { it.issue }

    private fun assertError(fragment: String, map: FactoryMap, conditions: ConditionLibrary = ConditionLibrary()) {
        val found = issues(map, conditions)
        assertTrue(
            found.any { it.severity == Severity.ERROR && fragment in it.message },
            "no error with '$fragment' in $found",
        )
    }

    @Test
    fun `a sound map has no findings`() {
        assertEquals(emptyList(), issues(valid))
    }

    @Test
    fun `a missing building is reported without blocking the save`() {
        val map = valid.copy(buildings = listOf(press), belts = valid.belts)

        val found = issues(map)

        assertEquals(listOf("Level 'spring-shop' has no building"), found.map { it.message })
        assertFalse(ValidatorRegistry.hasBlockingErrors(found))
    }

    @Test
    fun `a building, actor or prop with a blank skin is an error, a belt takes the default`() {
        val prop = MapProp("tree", TileCoordinate(1, 1), MapSize(1f, 1f), " ", "#000000")
        val map = valid.copy(
            buildings = listOf(press.copy(skin = ""), coil),
            actors = valid.actors.map { it.copy(skin = "") },
            props = listOf(prop),
            belts = listOf(belt.copy(skin = null)),
        )

        assertEquals(
            listOf(
                "Building 'press' has a blank skin",
                "Actor 'porter' has a blank skin",
                "Prop 'tree' has a blank skin",
            ),
            issues(map).map { it.message },
        )
        assertTrue(issues(map).all { it.severity == Severity.ERROR && it.fieldName == "skin" })
    }

    @Test
    fun `a level with two buildings is an error`() {
        val second = press.copy(id = "press-2", area = TileRect(20, 2, 4, 4))
        assertError("has 2 buildings", valid.copy(buildings = valid.buildings + second))
    }

    @Test
    fun `a building with an unknown level is an error`() {
        val stray = press.copy(id = "stray", levelId = "nowhere", area = TileRect(20, 2, 4, 4))
        assertError("unknown level 'nowhere'", valid.copy(buildings = valid.buildings + stray))
    }

    @Test
    fun `a supply link needs exactly one belt, and a belt a link`() {
        assertError("has no belt", valid.copy(belts = emptyList()))
        val twin = belt.copy(id = "twin", checkpoints = listOf(TileCoordinate(7, 16), TileCoordinate(11, 16)))
        assertError("has 2 belts", valid.copy(belts = listOf(belt, twin)))
        val stray = twin.copy(fromLevelId = "spring-shop", toLevelId = "wheel-works")
        assertError("has no supply link", valid.copy(belts = listOf(belt, stray)))
    }

    @Test
    fun `only a link without any belt offers a route proposal`() {
        val twin = belt.copy(id = "twin", checkpoints = listOf(TileCoordinate(7, 16), TileCoordinate(11, 16)))

        assertEquals(
            listOf<IssueFix?>(IssueFix.ProposeBeltRoute("wheel-works", "spring-shop")),
            issues(valid.copy(belts = emptyList())).map { it.fix }
        )
        assertTrue(issues(valid.copy(belts = listOf(belt, twin))).all { it.fix == null })
    }

    @Test
    fun `overlapping buildings are an error`() {
        assertError("overlap", valid.copy(buildings = listOf(press, coil.copy(area = TileRect(6, 13, 5, 4)))))
    }

    @Test
    fun `an element outside the camera limit is an error`() {
        val outside = TileCoordinate(40, 2)
        assertError(
            "Building 'press' reaches outside",
            valid.copy(buildings = listOf(press.copy(area = TileRect(32, 2, 5, 4)), coil)),
        )
        assertError(
            "Belt 'supply' reaches outside",
            valid.copy(belts = listOf(belt.copy(checkpoints = belt.checkpoints + outside))),
        )
        val wandering = route.copy(path = route.path + outside)
        assertError("Route 'walk' reaches outside", valid.copy(routes = listOf(wandering)))
        val prop = MapProp("tree", TileCoordinate(34, 0), MapSize(1.5f, 1f), "s", "#000000")
        assertError("Prop 'tree' reaches outside", valid.copy(props = listOf(prop)))
        assertEquals(emptyList(), issues(valid.copy(props = listOf(prop.copy(size = MapSize(1f, 1f))))))
    }

    @Test
    fun `a belt through a building is an error`() {
        val through = belt.copy(checkpoints = listOf(TileCoordinate(7, 12), TileCoordinate(12, 12)))
        assertError("runs through building 'coil'", valid.copy(belts = listOf(through)))
    }

    @Test
    fun `belts sharing a tile are an error`() {
        val crossing = belt.copy(id = "cross", checkpoints = listOf(TileCoordinate(9, 8), TileCoordinate(9, 16)))
        assertError("share a tile", valid.copy(belts = listOf(belt, crossing)))
    }

    @Test
    fun `route errors are reported`() {
        fun routed(route: MapRoute) = valid.copy(routes = listOf(route))
        assertError("at least two path points", routed(route.copy(path = route.path.take(1))))
        assertError("unknown actor 'ghost'", routed(route.copy(actorIds = listOf("ghost"))))
        val stage = Stage(Condition.Always, actorIds = listOf("ghost"))
        assertError("unknown actor 'ghost'", routed(route.copy(stages = listOf(stage))))
        val stop = route.stops.single()
        assertError("unknown meeting 'gone'", routed(route.copy(stops = listOf(stop.copy(meetingId = "gone")))))
        assertError("unknown role 'boss'", routed(route.copy(stops = listOf(stop.copy(role = "boss")))))
        assertError("stop outside its path", routed(route.copy(stops = listOf(stop.copy(pathIndex = 2)))))
    }

    @Test
    fun `a meeting role no route provides is an error`() {
        assertError("No route provides role 'loader'", valid.copy(routes = listOf(route.copy(stops = emptyList()))))
    }

    @Test
    fun `random and current-level conditions are errors in map stages, through refs too`() {
        fun staged(condition: Condition) =
            valid.copy(buildings = listOf(press.copy(stages = listOf(Stage(condition))), coil))
        assertError("random condition", staged(Condition.Random(0.5f)))
        val scoped = Condition.CounterAtLeast("shipped", CountScope.CURRENT_LEVEL, atLeast = 1)
        assertError("CURRENT_LEVEL", staged(Condition.Not(scoped)))
        val library = ConditionLibrary(
            listOf(
                NamedCondition("outer", Condition.Or(listOf(Condition.Ref("inner"), Condition.Ref("outer")))),
                NamedCondition("inner", Condition.Random(0.5f)),
            )
        )
        assertError("random condition", staged(Condition.Ref("outer")), library)
        assertError("unknown level 'nowhere'", staged(Condition.LevelCompleted("nowhere")))
    }

    @Test
    fun `route and prop stages are checked too`() {
        val stages = listOf(Stage(Condition.Random(1f)))
        assertError("route 'walk'", valid.copy(routes = listOf(route.copy(stages = stages))))
        val prop = MapProp("tree", TileCoordinate(1, 1), MapSize(1f, 1f), "s", "#000000", stages = stages)
        assertError("prop 'tree'", valid.copy(props = listOf(prop)))
    }

    @Test
    fun `each selection shows the findings that concern it`() {
        val broken = document.copy(factoryMap = valid.copy(buildings = listOf(press), belts = emptyList()))
        fun messages(selection: AssetSelection) =
            ValidatorRegistry.validate(selection, ValidationContext(broken, root, selection)).map { it.message }

        val level = messages(AssetSelection.Level("spring-shop"))
        assertTrue("Level 'spring-shop' has no building" in level)
        assertTrue("Supply link 'wheel-works' to 'spring-shop' has no belt" in level)
        assertTrue("Level 'spring-shop' has no building" in messages(AssetSelection.MapRoot))
        assertEquals(emptyList(), messages(AssetSelection.MapElement(MapElementKind.BUILDING, "press")))
    }
}
