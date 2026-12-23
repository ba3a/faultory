package com.faultory.editor.ui.map

import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.NamedCondition
import com.faultory.core.factorymap.BuildingStatus
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.FactoryMetric
import com.faultory.core.factorymap.MapActor
import com.faultory.core.factorymap.MapActorKind
import com.faultory.core.factorymap.MapBelt
import com.faultory.core.factorymap.MapMeeting
import com.faultory.core.factorymap.MapProp
import com.faultory.core.factorymap.MapRoute
import com.faultory.core.factorymap.MapSize
import com.faultory.core.factorymap.MeetingRole
import com.faultory.core.factorymap.Rate
import com.faultory.core.factorymap.RouteStop
import com.faultory.core.factorymap.Stage
import com.faultory.core.shop.TileCoordinate
import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.EditorSession
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.SelectionBus
import java.nio.file.Files
import java.nio.file.Path
import java.time.MonthDay
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapPreviewTest {
    private lateinit var root: Path
    private lateinit var session: EditorSession
    private val june = MapPreviewState(MonthDay.of(6, 15))

    @BeforeTest
    fun setUp() {
        SelectionBus.reset()
        root = EditorFixtures.copyToTempDir("map-preview-")
        session = EditorSession(AssetRepository(root), SelectionBus)
    }

    @AfterTest
    fun tearDown() {
        SelectionBus.reset()
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    private val supplier get() = session.document.levelCatalog.levels.first().id

    private fun prop(id: String, condition: Condition) = MapProp(
        id = id,
        position = TileCoordinate(1, 1),
        size = MapSize(1f, 1f),
        skin = id,
        fallbackColor = "#ffffff",
        stages = listOf(Stage(condition, visible = false))
    )

    /** The fixture project with a supply link, a belt, a staffed route through a meeting and two props. */
    private fun authored(document: EditorDocument): EditorDocument {
        val first = document.levelCatalog.levels.first()
        val levels = listOf(
            first,
            first.copy(
                id = consumer,
                supplyingLevelIds = listOf(first.id),
                unlockCondition = Condition.LevelCompleted(first.id)
            )
        )
        val map: FactoryMap = document.factoryMap.copy(
            belts = listOf(
                MapBelt("belt", levels[0].id, levels[1].id, listOf(TileCoordinate(0, 5), TileCoordinate(9, 5)))
            ),
            actors = listOf(MapActor("hand", MapActorKind.PERSON, "hand", 2f, MapSize(1f, 2f), "#000000")),
            routes = listOf(
                MapRoute(
                    id = "shift",
                    path = listOf(TileCoordinate(0, 0), TileCoordinate(30, 0)),
                    actorIds = listOf("hand"),
                    rate = Rate(base = 0f, perUnit = 60f, metric = FactoryMetric.WORKERS),
                    maxActors = 3,
                    stops = listOf(RouteStop(0, meetingId = "chat", role = "talker"))
                )
            ),
            meetings = listOf(MapMeeting("chat", listOf(MeetingRole("talker", "protest")), 60f, 5f)),
            props = listOf(
                prop("banner", Condition.EncounterTriggered("robot-protest")),
                prop("snow", Condition.CalendarBetween(MonthDay.of(12, 15), MonthDay.of(1, 10)))
            )
        )
        return document.copy(levelCatalog = document.levelCatalog.copy(levels = levels), factoryMap = map)
    }

    private val consumer = "preview-consumer"

    private fun preview(state: MapPreviewState): MapPreview = state.preview(authored(session.document))

    private fun MapPreview.run(seconds: Int = 3): MapPreview {
        repeat(seconds * 10) { scene.update(0.1f) }
        return this
    }

    @Test
    fun `good products of the supplier start its belt`() {
        assertTrue(preview(june).run().scene.cargo.isEmpty())

        val played = june.withResult(supplier) { it.copy(goodProducts = 5) }

        assertTrue(preview(played).run().scene.cargo.isNotEmpty())
    }

    @Test
    fun `the workers metric brings actors, who hold their meeting`() {
        assertTrue(preview(june).run().scene.actors.isEmpty())

        val staffed = june.withResult(consumer) { it.copy(workers = 4) }

        assertTrue(preview(staffed).run().scene.actors.any { it.action == "protest" })
    }

    @Test
    fun `automatic producers change a stage`() {
        val automated = Condition.FactoryMetricAtLeast(FactoryMetric.AUTOMATION_PERCENT, atLeast = 50)
        val document = authored(session.document)
        val staged = document.copy(factoryMap = document.factoryMap.copy(props = listOf(prop("arm", automated))))
        val manual = june.withResult(consumer) { it.copy(workers = 1) }
        assertTrue(manual.preview(staged).scene.isPropVisible("arm"))

        val half = manual.withResult(consumer) { it.copy(automaticProducers = 1) }

        assertFalse(half.preview(staged).scene.isPropVisible("arm"))
    }

    @Test
    fun `triggered encounters and the date switch stages`() {
        val summer = preview(june).scene
        assertTrue(summer.isPropVisible("banner"))
        assertTrue(summer.isPropVisible("snow"))

        val winter = preview(
            june.copy(date = MonthDay.of(12, 31), triggeredEncounterIds = setOf("robot-protest"))
        ).scene

        assertFalse(winter.isPropVisible("banner"))
        assertFalse(winter.isPropVisible("snow"))
    }

    @Test
    fun `stars unlock the next building`() {
        assertEquals(BuildingStatus.LOCKED, preview(june).levels.getValue(consumer).status)

        val starred = june.withResult(supplier) { it.copy(stars = 2) }
        val levels = preview(starred).levels

        assertEquals(2, levels.getValue(supplier).stars)
        assertFalse(levels.getValue(consumer).status == BuildingStatus.LOCKED)
    }

    @Test
    fun `the running preview follows the panel and unsaved edits`() {
        val run = MapPreviewRun(session, june)
        assertNull(run.update(0.1f))

        session.edit { authored(it) }
        run.isOn = true
        val first = assertNotNull(run.update(0.1f))
        assertTrue(run.update(0.1f) === first)
        assertTrue(first.scene.isPropVisible("banner"))

        run.state = run.state.copy(triggeredEncounterIds = setOf("robot-protest"))
        assertFalse(assertNotNull(run.update(0.1f)).scene.isPropVisible("banner"))

        session.edit { it.copy(factoryMap = it.factoryMap.copy(props = emptyList())) }
        assertTrue(assertNotNull(run.update(0.1f)).document === session.document)

        run.isOn = false
        assertNull(run.update(0.1f))
    }

    @Test
    fun `a preview writes no file and adds no history step`() {
        session.edit { authored(it) }
        session.history.clear()
        val files = filesOf(root)
        val document = session.document
        val run = MapPreviewRun(session, june.withResult(supplier) { it.copy(goodProducts = 3, workers = 2) })
        run.isOn = true

        repeat(50) { run.update(0.1f) }

        assertEquals(files, filesOf(root))
        assertTrue(session.document === document)
        assertNull(session.history.undo())
    }

    @Test
    fun `a condition that cannot be read is reported instead of a preview`() {
        session.edit {
            it.copy(factoryMap = it.factoryMap.copy(props = listOf(prop("lost", Condition.Ref("nowhere")))))
        }
        val run = MapPreviewRun(session, june)
        run.isOn = true

        assertNull(run.update(0.1f))
        assertTrue("nowhere" in assertNotNull(run.message))
    }

    @Test
    fun `a cycle in the named conditions is reported instead of a preview`() {
        session.edit {
            it.copy(
                conditionLibrary = ConditionLibrary(listOf(NamedCondition("loop", Condition.Ref("loop")))),
                factoryMap = it.factoryMap.copy(props = listOf(prop("lost", Condition.Ref("loop"))))
            )
        }
        val run = MapPreviewRun(session, june)
        run.isOn = true

        assertNull(run.update(0.1f))
        assertTrue("loop -> loop" in assertNotNull(run.message))
    }

    private fun filesOf(directory: Path): Map<String, Long> = Files.walk(directory).use { paths ->
        paths.iterator().asSequence()
            .filter(Files::isRegularFile)
            .associate { directory.relativize(it).toString() to Files.getLastModifiedTime(it).toMillis() }
    }
}
