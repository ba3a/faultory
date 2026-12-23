package com.faultory.editor.model

import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.TagWeight
import com.faultory.core.content.TerrainCatalog
import com.faultory.core.content.TerrainDefinition
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.EncounterCatalog
import com.faultory.core.encounters.EncounterDefinition
import com.faultory.core.encounters.EncounterEffect
import com.faultory.core.encounters.NamedCondition
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapBuilding
import com.faultory.core.factorymap.MapProp
import com.faultory.core.factorymap.MeetingRole
import com.faultory.core.factorymap.RouteStop
import com.faultory.core.factorymap.Stage
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.shop.CameraFraming
import com.faultory.core.shop.ScenerySpec
import com.faultory.core.shop.TerrainPatch
import com.faultory.core.shop.TileRect
import com.faultory.editor.EditorFixtures
import com.faultory.editor.backup.BackupService
import com.faultory.editor.repository.AssetPaths
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.repository.EditorJson
import com.faultory.editor.ui.inspector.EditorCommitter
import com.faultory.editor.ui.inspector.FloatEditor
import com.faultory.editor.ui.inspector.Inspector
import com.faultory.editor.ui.inspector.IntEditor
import com.faultory.editor.ui.inspector.LongEditor
import com.faultory.editor.ui.inspector.OptionalEditor
import com.faultory.editor.ui.inspector.PropertyEditor
import com.faultory.editor.ui.inspector.ReflectionForm
import com.faultory.editor.ui.inspector.StringEditor
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.SelectionBus
import kotlinx.serialization.json.jsonObject
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FactoryMapEditingTest {
    private lateinit var root: Path
    private lateinit var session: EditorSession
    private val bus = SelectionBus
    private val document get() = session.document
    private val map get() = document.factoryMap
    private val level = AssetSelection.Level("wheel-works")

    @BeforeTest
    fun setUp() {
        bus.reset()
        root = EditorFixtures.copyToTempDir("factory-map-editing-")
        session = EditorSession(AssetRepository(root), bus)
    }

    @AfterTest
    fun tearDown() {
        bus.reset()
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    private fun element(kind: MapElementKind, id: String) = AssetSelection.MapElement(kind, id)

    private fun change(change: (EditorDocument) -> EditorDocument) {
        session.history.endEdit()
        session.edit { change(it) }
    }

    private fun loadedByTheGame(): FactoryMap =
        FaultoryJson.instance.decodeFromString(root.resolve(AssetPaths.factoryMap).readText())

    private fun stage(condition: Condition, actorIds: List<String>? = null) =
        Stage(condition, actorIds = actorIds)

    /** One element of every kind, with the references between them filled in. */
    private fun populate() {
        MapElementKind.entries.forEach { kind ->
            assertIs<CreateResult.Success>(session.create(kind.collection, "a-${kind.label}"), kind.label)
        }
        change { current ->
            val meeting = current.factoryMap.meetings.single().copy(roles = listOf(MeetingRole("loader", "load")))
            val route = current.factoryMap.routes.single().copy(
                stops = listOf(RouteStop(pathIndex = 0, meetingId = "a-meeting", role = "loader")),
                stages = listOf(stage(Condition.LevelCompleted("wheel-works"), listOf("a-actor"))),
                textId = "gossip",
            )
            current.copy(
                factoryMap = current.factoryMap.copy(meetings = listOf(meeting), routes = listOf(route))
            )
        }
    }

    @Test
    fun `every kind is created, edited, saved and read by the game`() {
        populate()
        editThroughForm(BuildingCollection) { it.string("skin").value = "building_brick" }
        editThroughForm(BeltCollection) { assertTrue(it.optional("skin").apply("belt_rubber")) }
        editThroughForm(ActorCollection) { it.float("speed").value = 2.5f }
        editThroughForm(RouteCollection) { it.int("maxActors").value = 4 }
        editThroughForm(MeetingCollection) { it.float("seconds").value = 9f }
        editThroughForm(PropCollection) { it.string("skin").value = "prop_crate" }

        session.save()

        val loaded = loadedByTheGame()
        assertEquals(map, loaded)
        assertEquals(map, AssetRepository(root).load().factoryMap)
        assertEquals("building_brick", loaded.buildings.single().skin)
        assertEquals("belt_rubber", loaded.belts.single().skin)
        assertEquals(2.5f, loaded.actors.single().speed)
        assertEquals(4, loaded.routes.single().maxActors)
        assertEquals(9f, loaded.meetings.single().seconds)
        assertEquals("prop_crate", loaded.props.single().skin)
    }

    /** As the inspector does it: an untouched form changes nothing, a touched one is applied. */
    private fun <T : Any> editThroughForm(collection: MapCollection<T>, touch: (List<PropertyEditor>) -> Unit) {
        val id = "a-${collection.kind.label}"
        val entry = collection.find(document, id)!!
        val original = EditorJson.instance.encodeToJsonElement(collection.serializer, entry).jsonObject
        val editors = ReflectionForm.editorsFor(collection.serializer, entry)
        fun committed() = EditorJson.instance.decodeFromJsonElement(
            collection.serializer,
            EditorCommitter.commit(editors, original),
        )
        assertEquals(entry, committed(), collection.kind.label)

        touch(editors)
        val before = document
        session.history.endEdit()
        session.update(collection, id, committed())

        assertNotEquals(before, document, collection.kind.label)
    }

    private fun List<PropertyEditor>.named(name: String) = single { it.fieldName == name }
    private fun List<PropertyEditor>.string(name: String) = named(name) as StringEditor
    private fun List<PropertyEditor>.int(name: String) = named(name) as IntEditor
    private fun List<PropertyEditor>.float(name: String) = named(name) as FloatEditor
    private fun List<PropertyEditor>.optional(name: String) = named(name) as OptionalEditor

    @Test
    fun `the map's own form keeps the lists and the scenery, and applies an edit`() {
        populate()
        change {
            val scenery = ScenerySpec(
                floorTerrain = "yard",
                patches = listOf(TerrainPatch("grass", scale = 3f, threshold = 0.4f)),
                tagWeights = listOf(TagWeight("mossy", 2f)),
                seed = 7L,
            )
            it.copy(factoryMap = it.factoryMap.copy(scenery = scenery))
        }
        val before = map
        val original = EditorJson.instance.encodeToJsonElement(FactoryMap.serializer(), before).jsonObject
        val editors = ReflectionForm.editorsFor(FactoryMap.serializer(), before)
            .filterNot { it.fieldName in Inspector.MAP_LIST_FIELDS }
        fun committed() = EditorJson.instance.decodeFromJsonElement(
            FactoryMap.serializer(),
            EditorCommitter.commit(editors, original),
        )
        assertEquals(before, committed())

        editors.filterIsInstance<LongEditor>().single { it.fieldName == "seed" }.value = 42L
        change { it.copy(factoryMap = committed()) }
        session.save()

        assertEquals(before.copy(seed = 42L), loadedByTheGame())
    }

    @Test
    fun `every kind is renamed, duplicated and deleted`() {
        populate()
        MapElementKind.entries.forEach { kind ->
            val renamed = session.rename(element(kind, "a-${kind.label}"), "b-${kind.label}")
            assertEquals(RenameResult.Success(element(kind, "b-${kind.label}")), renamed)
            assertIs<DuplicateResult.Success>(session.duplicate(element(kind, "b-${kind.label}"), "copy"))
            assertEquals(listOf("b-${kind.label}", "copy"), kind.collection.ids(document))
        }
        session.save()
        assertEquals(map, loadedByTheGame())

        MapElementKind.entries.forEach { kind ->
            assertEquals(DeleteResult.Success, session.delete(element(kind, "b-${kind.label}")))
            assertEquals(listOf("copy"), kind.collection.ids(document))
        }
        session.save()
        assertEquals(map, loadedByTheGame())
    }

    @Test
    fun `renaming an actor or a meeting updates the routes in one step`() {
        populate()
        val before = document

        session.rename(element(MapElementKind.ACTOR, "a-actor"), "porter")

        assertEquals(listOf("porter"), map.routes.single().actorIds)
        assertEquals(listOf("porter"), map.routes.single().stages.single().actorIds)
        session.undo()
        assertEquals(before, document)

        session.rename(element(MapElementKind.MEETING, "a-meeting"), "dock")

        assertEquals("dock", map.routes.single().stops.single().meetingId)
    }

    @Test
    fun `deleting an actor or a meeting removes it from the routes in one step`() {
        populate()
        val before = document

        session.delete(element(MapElementKind.ACTOR, "a-actor"))

        assertEquals(emptyList(), map.routes.single().actorIds)
        assertEquals(emptyList(), map.routes.single().stages.single().actorIds)
        session.undo()
        assertEquals(before, document)

        session.delete(element(MapElementKind.MEETING, "a-meeting"))

        assertNull(map.routes.single().stops.single().meetingId)
        assertNull(map.routes.single().stops.single().role)
    }

    @Test
    fun `a level rename updates the map and every condition in one step`() {
        populate()
        val completed = Condition.LevelCompleted("wheel-works")
        change {
            it.copy(
                conditionLibrary = ConditionLibrary(listOf(NamedCondition("done", completed))),
                encounterCatalog = EncounterCatalog(
                    listOf(EncounterDefinition("beat", completed, EncounterEffect.MarkTriggered))
                ),
                factoryMap = it.factoryMap.copy(
                    belts = it.factoryMap.belts.map { belt ->
                        belt.copy(fromLevelId = "wheel-works", toLevelId = "wheel-works")
                    }
                ),
            )
        }
        val before = document

        session.rename(level, "press-hall")

        val renamed = Condition.LevelCompleted("press-hall")
        assertEquals("press-hall", map.buildings.single().levelId)
        assertEquals("press-hall", map.belts.single().fromLevelId)
        assertEquals("press-hall", map.belts.single().toLevelId)
        assertEquals(renamed, map.routes.single().stages.single().condition)
        assertEquals(renamed, document.conditionLibrary.namedConditions.single().body)
        assertEquals(renamed, document.encounterCatalog.encounters.single().condition)
        session.undo()
        assertEquals(before, document)
    }

    @Test
    fun `a proposed belt is one undo step`() {
        change {
            val buildings = listOf(
                MapBuilding("a", "maker", TileRect(1, 4, 3, 3), "s"),
                MapBuilding("b", "user", TileRect(12, 4, 3, 3), "s"),
            )
            val grounds = TileRect(0, 0, 20, 12)
            val camera = CameraFraming(grounds, grounds)
            it.copy(factoryMap = FactoryMap(grounds = grounds, camera = camera, buildings = buildings))
        }
        val before = document

        assertIs<BeltRoute.Found>(session.proposeBelt("maker", "user"))

        assertEquals("maker", map.belts.single().fromLevelId)
        session.undo()
        assertEquals(before, document)
    }

    @Test
    fun `a level delete takes its building and belts along in one step`() {
        populate()
        change {
            val belt = it.factoryMap.belts.single().copy(fromLevelId = "wheel-works")
            it.copy(factoryMap = it.factoryMap.copy(belts = listOf(belt)))
        }
        val before = document

        session.delete(level)

        assertEquals(emptyList(), map.buildings)
        assertEquals(emptyList(), map.belts)
        session.undo()
        assertEquals(before, document)
    }

    @Test
    fun `an encounter rename updates the map stages`() {
        val triggered = Condition.And(listOf(Condition.EncounterTriggered("beat")))
        change {
            it.copy(
                encounterCatalog = EncounterCatalog(
                    listOf(EncounterDefinition("beat", Condition.Always, EncounterEffect.MarkTriggered))
                ),
                factoryMap = it.factoryMap.copy(
                    buildings = listOf(building().copy(stages = listOf(stage(triggered))))
                ),
            )
        }

        val outcome = IdRenamer(document).rename(AssetSelection.Encounter("beat"), "protest")

        assertIs<RenameResult.Success>(outcome.result)
        assertEquals("protest", outcome.document.encounterCatalog.encounters.single().id)
        assertEquals(
            Condition.And(listOf(Condition.EncounterTriggered("protest"))),
            outcome.document.factoryMap.buildings.single().stages.single().condition,
        )
        assertIs<RenameResult.NotFound>(
            IdRenamer(document).rename(AssetSelection.Encounter("nobody"), "protest").result,
        )
    }

    private fun building(): MapBuilding = BuildingCollection.blank(document, "hall")

    @Test
    fun `references to levels, actors and meetings are found`() {
        populate()
        val index = ReferenceIndex(document)

        val levelSources = index.findReferencesTo(level).map { it.source }
        assertTrue(element(MapElementKind.BUILDING, "a-building") in levelSources)
        assertTrue(element(MapElementKind.ROUTE, "a-route") in levelSources)
        assertEquals(
            listOf("actorIds", "stages[0].actorIds"),
            index.findReferencesTo(element(MapElementKind.ACTOR, "a-actor")).map { it.field },
        )
        assertEquals(
            listOf("stops[0].meetingId"),
            index.findReferencesTo(element(MapElementKind.MEETING, "a-meeting")).map { it.field },
        )
    }

    @Test
    fun `a terrain rename reaches the map's scenery`() {
        change {
            it.copy(
                terrainCatalog = TerrainCatalog(listOf(TerrainDefinition(id = "yard", fallbackColor = "#000000"))),
                factoryMap = it.factoryMap.copy(scenery = ScenerySpec(floorTerrain = "yard")),
            )
        }
        val terrain = AssetSelection.Scenery(SceneryKind.TERRAIN, "yard")
        assertTrue(ReferenceIndex(document).findReferencesTo(terrain).any { it.source == AssetSelection.MapRoot })

        session.rename(terrain, "gravel")

        assertEquals("gravel", map.scenery.floorTerrain)
    }

    @Test
    fun `map texts are saved, and go with the last element that shows them`() {
        populate()
        val key = CatalogMessageKey.MAP_TEXT
        val locale = document.locales.locales().first()
        change {
            val prop = MapProp(
                id = "board",
                position = map.props.single().position,
                size = map.props.single().size,
                skin = "prop_board",
                fallbackColor = "#000000",
                textId = "gossip",
            )
            it.copy(
                translations = it.translations.withValue(key, key.category, "gossip", locale, "Hi"),
                factoryMap = it.factoryMap.copy(props = it.factoryMap.props + prop),
            )
        }
        session.save()
        assertEquals("Hi", AssetRepository(root).load().translations.value(key, key.category, "gossip", locale))

        session.delete(element(MapElementKind.ROUTE, "a-route"))
        assertEquals("Hi", document.translations.value(key, key.category, "gossip", locale))
        session.delete(element(MapElementKind.PROP, "board"))
        assertEquals("", document.translations.value(key, key.category, "gossip", locale))
    }

    @Test
    fun `a backup and restore round trip keeps the map, encounters and conditions`() {
        populate()
        change {
            it.copy(
                conditionLibrary = ConditionLibrary(listOf(NamedCondition("done", Condition.Always))),
                encounterCatalog = EncounterCatalog(
                    listOf(EncounterDefinition("beat", Condition.Never, EncounterEffect.MarkTriggered))
                ),
            )
        }
        val saved = document
        val bundle = BackupService(session).exportToDefaultDirectory()
        change {
            EditorDocument(
                it.shopCatalog,
                it.levelCatalog,
                it.locales,
                it.interfaceTexts,
                it.blueprints,
                translations = it.translations,
            )
        }
        session.save()

        BackupService(session).restore(bundle)

        val reloaded = AssetRepository(root).load()
        assertEquals(saved.factoryMap, reloaded.factoryMap)
        assertEquals(saved.encounterCatalog, reloaded.encounterCatalog)
        assertEquals(saved.conditionLibrary, reloaded.conditionLibrary)
    }

    @Test
    fun `the map itself can be neither renamed, duplicated nor deleted`() {
        assertIs<RenameResult.InvalidId>(session.rename(AssetSelection.MapRoot, "x"))
        assertIs<DuplicateResult.InvalidId>(session.duplicate(AssetSelection.MapRoot, "x"))
        assertIs<DeleteResult.Refused>(session.delete(AssetSelection.MapRoot))
    }
}
