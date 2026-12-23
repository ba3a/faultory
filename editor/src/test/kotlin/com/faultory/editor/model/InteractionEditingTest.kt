package com.faultory.editor.model

import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.CountScope
import com.faultory.core.encounters.EncounterDefinition
import com.faultory.core.encounters.EncounterEffect
import com.faultory.core.graphics.InteractionDefinition
import com.faultory.core.graphics.InteractionIds
import com.faultory.editor.EditorFixtures
import com.faultory.editor.backup.BackupBundle
import com.faultory.editor.repository.AssetPaths
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.repository.EditorJson
import com.faultory.editor.ui.inspector.animations.AnimationTargets
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.validation.Severity
import com.faultory.editor.validation.ValidationContext
import com.faultory.editor.validation.ValidationIssue
import com.faultory.editor.validation.ValidatorRegistry
import kotlinx.serialization.SerializationException
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class InteractionEditingTest {
    private lateinit var tempRoot: Path
    private lateinit var session: EditorSession
    private val document get() = session.document

    @BeforeTest
    fun setUp() {
        tempRoot = EditorFixtures.copyToTempDir("interaction-editing-")
        session = EditorSession(AssetRepository(tempRoot))
    }

    @AfterTest
    fun tearDown() {
        EditorFixtures.projectOf(tempRoot).toFile().deleteRecursively()
    }

    @Test
    fun `create, edit, rename, duplicate and delete are one undo step each`() {
        assertOneStep { session.create(InteractionCollection, "toss") }
        assertOneStep { session.update(InteractionCollection, "toss", find("toss").copy(durationSeconds = 2f)) }
        assertOneStep { session.rename(AssetSelection.Interaction("toss"), "throw") }
        assertOneStep { session.duplicate(AssetSelection.Interaction("throw"), "lob") }
        assertEquals(find("throw").copy(id = "lob"), find("lob"))
        assertOneStep { session.delete(AssetSelection.Interaction("lob")) }

        session.save()

        assertEquals(document.interactionCatalog, AssetRepository(tempRoot).load().interactionCatalog)
        assertEquals(2f, find("throw").durationSeconds)
    }

    @Test
    fun `a changed interaction action shows in a worker's animation grid`() {
        val worker = document.shopCatalog.workers.first { it.skin.isNotBlank() }.id
        fun rows() = AnimationTargets.forSelection(
            AssetSelection.Worker(worker),
            document.shopCatalog,
            document.blueprints,
            document.interactionCatalog,
        ).single().actions
        session.create(InteractionCollection, "toss")

        session.update(InteractionCollection, "toss", find("toss").copy(initiatorAction = "wind_up"))

        assertTrue("wind_up" in rows())
        assertTrue("toss_give" !in rows())
        session.undo()
        assertTrue("toss_give" in rows())
    }

    @Test
    fun `hand_off can be neither renamed nor deleted`() {
        val before = document

        val handOff = AssetSelection.Interaction(InteractionIds.HAND_OFF)
        assertIs<RenameResult.InvalidId>(session.rename(handOff, "other"))
        assertIs<DeleteResult.Refused>(session.delete(handOff))
        assertEquals(before, document)
    }

    @Test
    fun `validation reports a bad transfer point and a bad duration as errors`() {
        assertEquals(emptyList(), issuesOf(InteractionIds.HAND_OFF))

        listOf(-0.1f, 1.1f, Float.NaN).forEach { point ->
            edit { it.copy(payloadTransferAt = point) }
            assertError("payloadTransferAt")
        }
        edit { it.copy(payloadTransferAt = 0f, durationSeconds = 0f) }
        assertError("durationSeconds")
        edit { it.copy(payloadTransferAt = 1f, durationSeconds = -1f) }
        assertError("durationSeconds")
    }

    @Test
    fun `validation reports blank and duplicate ids as errors`() {
        val handOff = find(InteractionIds.HAND_OFF)

        session.edit { InteractionCollection.add(it, handOff) }
        assertError("id")

        session.edit { InteractionCollection.add(it, handOff.copy(id = " ")) }
        assertTrue(issuesOf(" ").any { it.severity == Severity.ERROR && it.fieldName == "id" })
    }

    @Test
    fun `validation reports a missing hand_off on the root and on every interaction`() {
        session.edit { it.copy(interactionCatalog = it.interactionCatalog.copy(interactions = emptyList())) }
        assertEquals(listOf(Severity.ERROR), validate(AssetSelection.InteractionsRoot).map { it.severity })

        session.create(InteractionCollection, "toss")

        assertEquals(listOf(Severity.ERROR), issuesOf("toss").map { it.severity })
        session.create(InteractionCollection, InteractionIds.HAND_OFF)
        assertEquals(emptyList(), issuesOf("toss"))
        assertEquals(emptyList(), validate(AssetSelection.InteractionsRoot))
    }

    @Test
    fun `rename and find references reach the conditions that count an interaction`() {
        session.create(InteractionCollection, "toss")
        val condition = Condition.CounterAtLeast(
            "interaction.started",
            CountScope.ALL_LEVELS,
            suffix = "definition.toss",
            atLeast = 1,
        )
        session.create(EncounterCollection, "seen")
        val seen = EncounterDefinition("seen", condition, EncounterEffect.MarkTriggered)
        session.update(EncounterCollection, "seen", seen)

        val references = ReferenceIndex(document).findReferencesTo(AssetSelection.Interaction("toss"))
        assertEquals(listOf(AssetSelection.Encounter("seen")), references.map { it.source })

        session.rename(AssetSelection.Interaction("toss"), "throw")

        val renamed = EncounterCollection.find(document, "seen")!!.condition
        assertEquals(condition.copy(suffix = "definition.throw"), renamed)

        session.delete(AssetSelection.Interaction("throw"))
        assertError(AssetSelection.Encounter("seen"), "condition")
    }

    @Test
    fun `a broken interactions file is not read as empty`() {
        tempRoot.resolve(AssetPaths.interactionCatalog).writeText("{ broken")

        assertFailsWith<SerializationException> { AssetRepository(tempRoot).load() }
    }

    @Test
    fun `a backup holds the interactions`() {
        session.create(InteractionCollection, "toss")

        val json = EditorJson.instance.encodeToString(BackupBundle.serializer(), BackupBundle(document = document))

        assertEquals(document.interactionCatalog, BackupBundle.decode(json).document.interactionCatalog)
    }

    private fun assertOneStep(change: () -> Unit) {
        val before = document
        change()
        val after = document
        assertTrue(after != before)
        session.undo()
        assertEquals(before, document)
        session.redo()
        assertEquals(after, document)
    }

    private fun find(id: String): InteractionDefinition = InteractionCollection.find(document, id)!!

    private fun edit(change: (InteractionDefinition) -> InteractionDefinition) =
        session.update(InteractionCollection, InteractionIds.HAND_OFF, change(find(InteractionIds.HAND_OFF)))

    private fun assertError(fieldName: String) =
        assertError(AssetSelection.Interaction(InteractionIds.HAND_OFF), fieldName)

    private fun assertError(selection: AssetSelection, fieldName: String) {
        val issues = validate(selection)
        assertTrue(issues.any { it.severity == Severity.ERROR && it.fieldName == fieldName }, issues.toString())
    }

    private fun issuesOf(id: String): List<ValidationIssue> = validate(AssetSelection.Interaction(id))

    private fun validate(selection: AssetSelection): List<ValidationIssue> =
        ValidatorRegistry.validate(selection, ValidationContext(document, tempRoot, selection))
}
