package com.faultory.editor.ui.inspector

import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.CountScope
import com.faultory.core.encounters.EncounterDefinition
import com.faultory.core.encounters.EncounterEffect
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapActor
import com.faultory.core.factorymap.MapActorKind
import com.faultory.core.factorymap.MapBuilding
import com.faultory.core.factorymap.MapMeeting
import com.faultory.core.factorymap.MapRoute
import com.faultory.core.factorymap.MapSize
import com.faultory.core.factorymap.MeetingRole
import com.faultory.core.factorymap.Rate
import com.faultory.core.factorymap.RouteStop
import com.faultory.core.factorymap.Stage
import com.faultory.core.graphics.InteractionCatalog
import com.faultory.core.graphics.InteractionDefinition
import com.faultory.core.graphics.SkinActionCatalog
import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.repository.EditorJson
import com.faultory.editor.ui.tree.AssetSelection
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.jsonObject
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ReferenceChoicesTest {
    private lateinit var root: Path
    private lateinit var document: EditorDocument
    private val interactions = InteractionCatalog(
        listOf(InteractionDefinition("toss", "toss_give", "toss_take", 1f, 0.5f)),
    )

    private val route = MapRoute(
        id = "walk",
        path = emptyList(),
        actorIds = listOf("porter"),
        rate = Rate(1f),
        maxActors = 1,
        stops = listOf(RouteStop(pathIndex = 0, meetingId = "dock", role = "loader")),
    )

    @BeforeTest
    fun setUp() {
        root = EditorFixtures.copyToTempDir("reference-choices-")
        val loaded = AssetRepository(root).load()
        val map: FactoryMap = loaded.factoryMap.copy(
            actors = listOf(actor("porter", MapActorKind.PERSON), actor("truck", MapActorKind.VEHICLE)),
            routes = listOf(route),
            meetings = listOf(MapMeeting("dock", listOf(MeetingRole("loader", "idle")), 1f, 1f)),
        )
        document = loaded.copy(factoryMap = map, interactionCatalog = interactions)
    }

    @AfterTest
    fun tearDown() {
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    private fun actor(id: String, kind: MapActorKind) = MapActor(id, kind, "s", 1f, MapSize(1f, 1f), "#000000")

    private fun choices() = ReferenceChoices(document)

    private fun <T> json(serializer: KSerializer<T>, value: T) =
        EditorJson.instance.encodeToJsonElement(serializer, value).jsonObject

    private fun element(kind: MapElementKind, id: String) = AssetSelection.MapElement(kind, id)

    private val person get() = SkinActionCatalog.workerActions(interactions)

    @Test
    fun `levels and blueprints are listed by id and by path`() {
        val form = FormValues(AssetSelection.Level("wheel-works"))

        assertEquals(document.levelCatalog.levels.map { it.id }, choices().ids(CatalogType.LEVEL, form))
        assertEquals(document.blueprints.keys.sorted(), choices().ids(CatalogType.BLUEPRINT, form))
    }

    @Test
    fun `an unknown value stays in the list and is marked`() {
        val form = FormValues(AssetSelection.Level("wheel-works"))

        val entries = choices().choices(CatalogType.LEVEL, "gone", form, withNone = false)

        assertEquals(Choice("gone", "gone (unknown)"), entries.last())
        val known = choices().choices(CatalogType.LEVEL, "wheel-works", form, withNone = false)
        assertEquals(listOf(Choice("wheel-works", "wheel-works")), known)
    }

    @Test
    fun `a route offers the actions of the kinds of its actors as the form holds them`() {
        val selection = element(MapElementKind.ROUTE, "walk")
        fun actions(edited: MapRoute) = choices().ids(
            CatalogType.ACTION,
            FormValues(selection, json(MapRoute.serializer(), edited), json(RouteStop.serializer(), RouteStop(0))),
        )

        assertEquals(person, actions(route))
        assertEquals(SkinActionCatalog.vehicle, actions(route.copy(actorIds = listOf("truck"))))
        val both = (person + SkinActionCatalog.vehicle).distinct()
        assertEquals(both, actions(route.copy(actorIds = emptyList())))
        assertTrue("toss_give" in actions(route))
    }

    @Test
    fun `a stage offers the actions of its element`() {
        val building = MapBuilding("hall", "wheel-works", document.factoryMap.grounds, "s")
        val form = FormValues(
            element(MapElementKind.BUILDING, "hall"),
            json(MapBuilding.serializer(), building),
            json(Stage.serializer(), Stage(Condition.Always)),
        )

        assertEquals(SkinActionCatalog.building, choices().ids(CatalogType.ACTION, form))
        val prop = form.copy(selection = element(MapElementKind.PROP, "sign"))
        assertEquals(SkinActionCatalog.prop, choices().ids(CatalogType.ACTION, prop))
    }

    @Test
    fun `a meeting role offers the actions of the actors that provide it`() {
        fun actions(role: String) = choices().ids(
            CatalogType.ACTION,
            FormValues(
                element(MapElementKind.MEETING, "dock"),
                local = json(MeetingRole.serializer(), MeetingRole(role, "idle")),
            ),
        )

        assertEquals(person, actions("loader"))
        assertEquals((person + SkinActionCatalog.vehicle).distinct(), actions("nobody"))
    }

    @Test
    fun `a stop role is one of the chosen meeting`() {
        val stop = json(RouteStop.serializer(), route.stops[0])
        val form = FormValues(element(MapElementKind.ROUTE, "walk"), local = stop)

        assertEquals(listOf("loader"), choices().ids(CatalogType.MEETING_ROLE, form))
    }

    private fun counterForm(counterName: String) = FormValues(
        AssetSelection.Encounter("e"),
        local = json(Condition.serializer(), Condition.CounterAtLeast(counterName, CountScope.ALL_LEVELS, atLeast = 1)),
    )

    @Test
    fun `counters are those of the events and those the encounters write`() {
        val written = EncounterDefinition("e", Condition.Never, EncounterEffect.IncrementCounter("met.__all__.boss"))
        val unreadable = EncounterDefinition("f", Condition.Never, EncounterEffect.IncrementCounter("loose"))
        document = document.copy(
            encounterCatalog = document.encounterCatalog.copy(encounters = listOf(written, unreadable)),
        )

        val names = choices().ids(CatalogType.COUNTER_NAME, counterForm(""))

        assertTrue("qa.completed" in names && "met" in names, names.toString())
        assertFalse("loose" in names || "met.__all__.boss" in names)
        assertEquals(listOf("boss"), choices().ids(CatalogType.COUNTER_SUFFIX, counterForm("met")))
        assertTrue(choices().acceptsText(CatalogType.COUNTER_SUFFIX, counterForm("met")))
    }

    @Test
    fun `suffixes are the full values and catalog ids of the chosen counter`() {
        fun suffixes(name: String) = choices().ids(CatalogType.COUNTER_SUFFIX, counterForm(name))
        val product = document.shopCatalog.products.first().id

        assertEquals(
            listOf("outcome.caught", "outcome.missed", "outcome.false_positive", "outcome.passed"),
            suffixes("qa.completed"),
        )
        assertEquals(listOf("definition.toss"), suffixes("interaction.started"))
        val shipped = suffixes("shipped")
        assertTrue("product.$product" in shipped, shipped.toString())
        assertNotNull(shipped.firstOrNull { it == "quality.good.product.$product" })
        assertFalse(choices().acceptsText(CatalogType.COUNTER_SUFFIX, counterForm("shipped")))
        assertTrue(choices().acceptsText(CatalogType.COUNTER_SUFFIX, counterForm("level.completed")))
    }

    @Test
    fun `a typed suffix of a free text breakdown is not marked`() {
        fun label(counter: String, suffix: String) = choices()
            .choices(CatalogType.COUNTER_SUFFIX, suffix, counterForm(counter), withNone = false)
            .single { it.value == suffix }.label

        assertEquals("stars.3", label("level.completed", "stars.3"))
        assertEquals("stars. (unknown)", label("level.completed", "stars."))
        assertEquals("moons.3 (unknown)", label("level.completed", "moons.3"))
        assertEquals("stars.3 (unknown)", label("qa.completed", "stars.3"))
    }

    @Test
    fun `counter keys are the event totals and the written keys, as written`() {
        val written = EncounterDefinition("e", Condition.Never, EncounterEffect.IncrementCounter("Loose Key"))
        document = document.copy(encounterCatalog = document.encounterCatalog.copy(encounters = listOf(written)))
        val form = FormValues(AssetSelection.Encounter("e"))

        val keys = choices().ids(CatalogType.COUNTER_KEY, form)

        assertTrue("qa.completed.__all__" in keys && "Loose Key" in keys, keys.toString())
        val typed = choices().choices(CatalogType.COUNTER_KEY, "My.new_key", form, withNone = false)
        assertEquals(Choice("My.new_key", "My.new_key"), typed.last())
        assertTrue(choices().acceptsText(CatalogType.COUNTER_KEY, form))
    }

    @Test
    fun `the form reads the object that holds a nested field`() {
        val form = FormObject(
            ReflectionForm.editorsFor(MapRoute.serializer(), route),
            json(MapRoute.serializer(), route),
        )
        val stops = form.editors.single { it.fieldName == "stops" } as ClassListEditor
        val role = stops.items.single().editors.single { it.fieldName == "role" }

        assertEquals(json(RouteStop.serializer(), route.stops[0]), form.objectOf(role)!!.json())
    }

    @Test
    fun `every field of spec 4 2 has a picker`() {
        fun <T> types(serializer: KSerializer<T>, value: T) = FormObject(
            ReflectionForm.editorsFor(serializer, value),
            json(serializer, value),
        ).walk().flatMap { it.editors }.mapNotNull {
            when (it) {
                is IdReferenceEditor -> it.fieldName to it.catalogType
                is IdReferenceListEditor -> it.fieldName to it.catalogType
                else -> null
            }
        }.toMap()

        val level = types(
            com.faultory.core.content.LevelDefinition.serializer(),
            document.levelCatalog.levels.first(),
        )
        assertEquals(CatalogType.LEVEL, level["recommendedNextLevelId"])
        assertEquals(CatalogType.LEVEL, level["supplyingLevelIds"])
        assertEquals(CatalogType.BLUEPRINT, level["shopAssetPath"])

        val increment = EncounterDefinition("e", Condition.Never, EncounterEffect.IncrementCounter("k"))
        val condition = Condition.CounterAtLeast("a", CountScope.ALL_LEVELS, atLeast = 1)
        val staged = route.copy(stages = listOf(Stage(condition)))
        val walked = FormObject(
            ReflectionForm.editorsFor(MapRoute.serializer(), staged),
            json(MapRoute.serializer(), staged),
        ).walk().flatMap { it.editors }.filterIsInstance<IdReferenceEditor>()
            .map { it.fieldName to it.catalogType }.toList()
        assertTrue(walked.count { it == "action" to CatalogType.ACTION } == 2, walked.toString())
        assertTrue("role" to CatalogType.MEETING_ROLE in walked)
        assertTrue("counterName" to CatalogType.COUNTER_NAME in walked)
        assertTrue("suffix" to CatalogType.COUNTER_SUFFIX in walked)

        val effect = FormObject(
            ReflectionForm.editorsFor(EncounterDefinition.serializer(), increment),
            json(EncounterDefinition.serializer(), increment),
        ).walk().flatMap { it.editors }.filterIsInstance<IdReferenceEditor>().single()
        assertEquals("counterKey" to CatalogType.COUNTER_KEY, effect.fieldName to effect.catalogType)

        val meeting = types(MapMeeting.serializer(), document.factoryMap.meetings.single())
        assertEquals(CatalogType.ACTION, meeting["action"])
    }
}
