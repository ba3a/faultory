package com.faultory.editor.ui.inspector

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.MachineSpec
import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.MachineCollection
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.repository.EditorJson
import com.faultory.editor.validation.Severity
import com.faultory.editor.validation.ValidatorRegistry
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.jsonObject
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FormStateTest {
    private lateinit var root: Path
    private lateinit var session: EditorSession
    private val state = FormState()

    private val machine get() = session.document.shopCatalog.machines.first()
    private val level get() = session.document.levelCatalog.levels.first()

    @BeforeTest
    fun setUp() {
        root = EditorFixtures.copyToTempDir("form-state-")
        session = EditorSession(AssetRepository(root))
    }

    @AfterTest
    fun tearDown() {
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    private fun <T> formOf(serializer: KSerializer<T>, instance: T): FormObject = FormObject(
        ReflectionForm.editorsFor(serializer, instance),
        EditorJson.instance.encodeToJsonElement(serializer, instance).jsonObject,
    )

    private fun machineForm() = formOf(MachineSpec.serializer(), machine)

    private fun submit(form: FormObject) {
        val id = machine.id
        state.submit(MachineSpec.serializer(), form) { session.update(MachineCollection, id, it) }
    }

    private inline fun <reified E : PropertyEditor> FormObject.field(name: String): E =
        editors.single { it.fieldName == name } as E

    @Test
    fun `a producer without a recipe keeps the last valid machine and blocks saving`() {
        val valid = machine
        val form = machineForm()

        form.field<NullableEditor>("recipe").clear()
        submit(form)

        assertEquals(valid, machine)
        assertTrue(state.isInvalid)
        assertTrue("requires a recipe" in state.issues.single().message, state.issues.toString())
        assertTrue(ValidatorRegistry.hasBlockingErrors(state.issues))

        form.field<NullableEditor>("recipe").inflate()
        submit(form)

        assertFalse(state.isInvalid)
        assertNotNull(machine.recipe)
    }

    @Test
    fun `an optional block can be cleared and added again, and one undo reverts the clear`() {
        val form = machineForm()
        form.field<NullableEditor>("qaProfile").inflate()
        submit(form)
        val added = machine
        assertNotNull(added.qaProfile)

        form.field<NullableEditor>("qaProfile").clear()
        submit(form)

        assertNull(machine.qaProfile)
        assertFalse(state.isInvalid)
        session.undo()
        assertEquals(added, machine)
    }

    @Test
    fun `every optional block of the content forms can be cleared`() {
        val names = listOf(formOf(LevelDefinition.serializer(), level), machineForm())
            .flatMap { it.editors }
            .filterIsInstance<NullableEditor>()
            .map { it.fieldName }

        assertEquals(listOf("lesson", "upgradeTree", "qaProfile", "recipe"), names)
    }

    @Test
    fun `one undo reverts a pick`() {
        val before = level
        val other = session.document.levelCatalog.levels.last().id

        fun pick(change: (FormObject) -> Unit) {
            val form = formOf(LevelDefinition.serializer(), before)
            change(form)
            state.submit(LevelDefinition.serializer(), form) { session.updateLevel(before.id, it) }
            assertNotEquals(before, level)
            session.undo()
            assertEquals(before, level)
        }

        pick { it.field<IdReferenceEditor>("recommendedNextLevelId").value = other }
        pick { it.field<IdReferenceListEditor>("supplyingLevelIds").add(other) }
    }

    @Test
    fun `a filled optional block opens with its own values`() {
        val recipe = machineForm().field<NullableEditor>("recipe")

        val output = recipe.children.single { it.fieldName == "outputProductId" }

        assertEquals(StringEditor("outputProductId", machine.recipe!!.outputProductId), output)
    }

    @Test
    fun `a number that does not parse is kept and reported until it does`() {
        val form = machineForm()
        val cost = form.field<IntEditor>("installCost")
        val before = machine.installCost

        assertTrue(state.type(cost, "7x"))
        submit(form)

        assertEquals("7x", state.rejectedText(cost))
        assertEquals(before, machine.installCost)
        assertEquals(Severity.ERROR, state.issues.single().severity)
        assertEquals("installCost", state.issues.single().fieldName)

        assertTrue(state.type(cost, "80"))
        submit(form)

        assertFalse(state.isInvalid)
        assertEquals(80, machine.installCost)
    }

    @Test
    fun `typing the old value back over a rejected one counts as a change`() {
        val cost = machineForm().field<IntEditor>("installCost")
        val shown = cost.value.toString()

        state.type(cost, "")

        assertTrue(state.type(cost, shown))
        assertFalse(state.type(cost, shown))
        assertFalse(state.isInvalid)
    }

    @Test
    fun `an unfinished day and a broken optional number are invalid values`() {
        val date = DateEditor("from", "01-01")
        val optional = OptionalEditor("max", null, OptionalEditor.Kind.FLOAT)

        state.type(date, "12-")
        state.type(optional, "1e")

        assertEquals(setOf("from", "max"), state.issues.map { it.fieldName }.toSet())
        state.type(optional, "")
        state.type(date, "12-24")
        assertFalse(state.isInvalid)
    }

    @Test
    fun `a rejected text goes with the field that held it`() {
        val form = machineForm()
        val recipe = form.field<NullableEditor>("recipe")
        val duration = recipe.children.single { it.fieldName == "durationSeconds" }
        state.type(duration, "x")

        form.field<NullableEditor>("recipe").clear()
        recipe.inflate()
        submit(form)

        assertNull(state.rejectedText(duration))
        assertFalse(state.isInvalid)
    }

    @Test
    fun `clear forgets everything`() {
        state.type(IntEditor("a"), "x")

        state.clear()

        assertFalse(state.isInvalid)
        assertTrue(state.issues.isEmpty())
    }
}
