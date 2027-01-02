package com.faultory.editor.model

import com.faultory.core.audio.EventSound
import com.faultory.core.audio.SoundCatalog
import com.faultory.core.content.LevelWave
import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.VisitorDefinition
import com.faultory.core.content.VisitorGroup
import com.faultory.core.content.WaveContent
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.CountScope
import com.faultory.core.encounters.EncounterDefinition
import com.faultory.core.encounters.EncounterEffect
import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopDoor
import com.faultory.core.shop.TileCoordinate
import com.faultory.editor.EditorFixtures
import com.faultory.editor.backup.BackupBundle
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.repository.EditorJson
import com.faultory.editor.ui.inspector.CatalogType
import com.faultory.editor.ui.inspector.FormValues
import com.faultory.editor.ui.inspector.ReferenceChoices
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.validation.Severity
import com.faultory.editor.validation.ValidationContext
import com.faultory.editor.validation.ValidationIssue
import com.faultory.editor.validation.ValidatorRegistry
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Visitors, the waves that bring them, and the doors they come through. */
class VisitorEditingTest {
    private lateinit var tempRoot: Path
    private lateinit var session: EditorSession
    private val document get() = session.document
    private val level get() = document.levelCatalog.levels.first()
    private val shop get() = document.blueprints.getValue(level.shopAssetPath)
    private val groups get() = level.waves.flatMap { (it.content as WaveContent.Visitors).groups }

    /** On the west edge, where the fixture has no belt. */
    private val door get() = ShopDoor("west", TileCoordinate(shop.floor.x, shop.floor.maxY), Orientation.WEST)

    @BeforeTest
    fun setUp() {
        tempRoot = EditorFixtures.copyToTempDir("visitor-editing-")
        session = EditorSession(AssetRepository(tempRoot))
        assertIs<CreateResult.Success>(session.create(VisitorCollection, "guest"))
        editShop { it.copy(doors = listOf(door)) }
        editWaves(wave("first"))
    }

    @AfterTest
    fun tearDown() {
        EditorFixtures.projectOf(tempRoot).toFile().deleteRecursively()
    }

    private fun wave(
        id: String,
        start: Float = 20f,
        warning: Float = 10f,
        group: VisitorGroup = VisitorGroup("guest", 2, "west"),
    ) = LevelWave(id, start, warning, WaveContent.Visitors(listOf(group)))

    private fun editWaves(vararg waves: LevelWave) = session.updateLevel(level.id, level.copy(waves = waves.toList()))

    private fun editShop(change: (ShopBlueprint) -> ShopBlueprint) =
        session.updateBlueprint(level.shopAssetPath, change(shop))

    private fun editGuest(change: (VisitorDefinition) -> VisitorDefinition) =
        session.update(VisitorCollection, "guest", change(VisitorCollection.find(document, "guest")!!))

    @Test
    fun `visitors, doors and waves survive a save and a backup`() {
        editGuest { it.copy(visitSeconds = 12f) }
        session.save()

        val reopened = AssetRepository(tempRoot).load()
        val json = EditorJson.instance.encodeToString(BackupBundle.serializer(), BackupBundle(document = reopened))

        assertEquals(document, reopened)
        assertEquals(12f, reopened.visitorCatalog.visitors.single().visitSeconds)
        assertEquals(document.visitorCatalog, BackupBundle.decode(json).document.visitorCatalog)
    }

    @Test
    fun `a rename follows into waves, counters and sounds`() {
        val counting = EncounterDefinition(
            id = "crowd",
            condition = Condition.CounterAtLeast("visitor.entered", CountScope.ALL_LEVELS, "kind.guest", atLeast = 1),
            effect = EncounterEffect.MarkTriggered,
        )
        val sound = EventSound("visitor.entered", "bell", suffix = "kind.guest")
        session.edit {
            EncounterCollection.add(it, counting).copy(soundCatalog = SoundCatalog(eventSounds = listOf(sound)))
        }
        val references = ReferenceIndex(document).findReferencesTo(AssetSelection.Visitor("guest"))
        assertEquals(
            setOf(AssetSelection.Level(level.id), AssetSelection.Encounter("crowd")),
            references.map { it.source }.toSet(),
        )

        assertIs<RenameResult.Success>(session.rename(AssetSelection.Visitor("guest"), "friend"))

        assertEquals(listOf("friend"), VisitorCollection.ids(document))
        assertEquals(listOf("friend"), groups.map { it.kindId })
        val condition = EncounterCollection.find(document, "crowd")!!.condition as Condition.CounterAtLeast
        assertEquals("kind.friend", condition.suffix)
        assertEquals("kind.friend", document.soundCatalog.eventSounds.single().suffix)
    }

    @Test
    fun `a delete takes the visitor out of the waves`() {
        assertIs<DeleteResult.Success>(session.delete(AssetSelection.Visitor("guest")))

        assertEquals(emptyList(), document.visitorCatalog.visitors)
        assertEquals(emptyList(), groups)
        assertEquals(listOf(Severity.WARNING), waveIssues().map { it.severity })
    }

    @Test
    fun `a duplicate has a new id and the same fields`() {
        editGuest { it.copy(visitSeconds = 12f) }

        assertIs<DuplicateResult.Success>(session.duplicate(AssetSelection.Visitor("guest"), "other"))

        assertEquals(12f, VisitorCollection.find(document, "other")!!.visitSeconds)
    }

    @Test
    fun `the worker of a visitor follows a rename and cannot be deleted`() {
        val workerId = VisitorCollection.find(document, "guest")!!.workerId
        val references = ReferenceIndex(document).findReferencesTo(AssetSelection.Worker(workerId))
        assertTrue(references.any { it.source == AssetSelection.Visitor("guest") })

        session.rename(AssetSelection.Worker(workerId), "renamed")

        assertEquals("renamed", VisitorCollection.find(document, "guest")!!.workerId)
        assertIs<DeleteResult.Refused>(session.delete(AssetSelection.Worker("renamed")))
    }

    @Test
    fun `a group picks among the visitors and the doors of the level's shop`() {
        val form = FormValues(
            AssetSelection.Level(level.id),
            root = JsonObject(mapOf("shopAssetPath" to JsonPrimitive(level.shopAssetPath))),
            local = JsonObject(emptyMap()),
        )

        assertEquals(listOf("guest"), ReferenceChoices(document).ids(CatalogType.VISITOR, form))
        assertEquals(listOf("west"), ReferenceChoices(document).ids(CatalogType.DOOR, form))
    }

    @Test
    fun `a valid visitor, wave and door have no issues`() {
        assertEquals(emptyList(), issuesOf(AssetSelection.Visitor("guest")))
        assertEquals(emptyList(), waveIssues())
        assertEquals(emptyList(), doorIssues())
    }

    @Test
    fun `validation reports a visitor's unknown worker, duplicate id and numbers`() {
        editGuest { it.copy(workerId = "nobody", visitSeconds = 0f) }
        session.edit { VisitorCollection.add(it, VisitorCollection.find(it, "guest")!!) }

        val issues = issuesOf(AssetSelection.Visitor("guest"))

        assertEquals(listOf("id", "workerId", "visitSeconds"), issues.map { it.fieldName })
        assertTrue(issues.all { it.severity == Severity.ERROR })
    }

    @Test
    fun `validation reports what is wrong with a kind that breaks machines`() {
        editGuest { it.copy(behaviour = VisitorBehaviour.BreakMachines()) }
        assertEquals(emptyList(), issuesOf(AssetSelection.Visitor("guest")))

        editGuest { it.copy(behaviour = VisitorBehaviour.BreakMachines(breakSeconds = 0f, machineLimit = 0)) }

        val issues = issuesOf(AssetSelection.Visitor("guest"))
        assertEquals(listOf("behaviour.breakSeconds", "behaviour.machineLimit"), issues.map { it.fieldName })
        assertTrue(issues.all { it.severity == Severity.ERROR })
    }

    @Test
    fun `validation reports what is wrong with a wave`() {
        val shiftEnd = shop.shiftLengthSeconds
        val cases = mapOf(
            wave("w", group = VisitorGroup("nobody", 1, "west")) to "waves[0].content.groups[0].kindId",
            wave("w", group = VisitorGroup("guest", 1, "nowhere")) to "waves[0].content.groups[0].doorId",
            wave("w", group = VisitorGroup("guest", 0, "west")) to "waves[0].content.groups[0].count",
            wave("w", start = -1f) to "waves[0].startSeconds",
            wave("w", start = shiftEnd + 1f) to "waves[0].startSeconds",
            wave("w", warning = -1f) to "waves[0].warningSeconds",
        )
        for ((wave, field) in cases) {
            editWaves(wave)
            assertEquals(listOf(Severity.ERROR to field), waveIssues().map { it.severity to it.fieldName })
        }
        editWaves(wave("w"), wave("w", start = shiftEnd))
        assertEquals(listOf<String?>("waves[1].id"), waveIssues().map { it.fieldName })
    }

    @Test
    fun `validation reports what is wrong with an update`() {
        fun update(groupCount: Int = 3, seconds: Float = 15f) =
            LevelWave("update", 20f, content = WaveContent.MachineUpdate(groupCount, seconds))
        for ((wave, field) in mapOf(
            update(groupCount = 0) to "waves[0].content.groupCount",
            update(seconds = 0f) to "waves[0].content.secondsPerGroup",
        )) {
            editWaves(wave)
            assertEquals(listOf(Severity.ERROR to field), waveIssues().map { it.severity to it.fieldName })
        }
        editWaves(update())
        assertEquals(emptyList(), waveIssues())
        assertIs<DeleteResult.Success>(session.delete(AssetSelection.Visitor("guest")))
        assertEquals(listOf(update()), level.waves)
    }

    @Test
    fun `validation reports what is wrong with a door`() {
        val floor = shop.floor
        val cases = listOf(
            door.copy(tile = TileCoordinate(floor.x + 1, floor.maxY - 1)) to "doors[0].tile",
            door.copy(tile = TileCoordinate(floor.x - 1, floor.maxY)) to "doors[0].tile",
            door.copy(side = Orientation.EAST) to "doors[0].side",
        )
        for ((wrong, field) in cases) {
            editShop { it.copy(doors = listOf(wrong)) }
            assertEquals(listOf(Severity.ERROR to field), doorIssues().map { it.severity to it.fieldName })
        }

        editShop { it.copy(doors = listOf(door, door)) }
        assertEquals(listOf<String?>("doors[1].id"), doorIssues().map { it.fieldName })

        val edgeBelt = ConveyorBelt("edge", listOf(door.tile, TileCoordinate(floor.x + 2, floor.maxY)))
        editShop { it.copy(doors = listOf(door), conveyorBelts = listOf(edgeBelt)) }
        assertTrue("on a belt" in doorIssues().single().message)
    }

    @Test
    fun `a door of a shop without belts cannot reach one`() {
        editShop { it.copy(doors = listOf(door), conveyorBelts = emptyList()) }

        assertTrue("cannot reach a belt" in doorIssues().single().message)
    }

    private fun waveIssues() =
        issuesOf(AssetSelection.Level(level.id)).filter { it.fieldName.orEmpty().startsWith("waves") }

    private fun doorIssues() =
        issuesOf(AssetSelection.Blueprint(level.shopAssetPath)).filter { it.fieldName.orEmpty().startsWith("doors") }

    private fun issuesOf(selection: AssetSelection): List<ValidationIssue> =
        ValidatorRegistry.validate(selection, ValidationContext(document, tempRoot, selection))
}
