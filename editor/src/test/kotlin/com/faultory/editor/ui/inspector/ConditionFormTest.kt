package com.faultory.editor.ui.inspector

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.MachineRecipe
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.WorkerProfile
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.EncounterDefinition
import com.faultory.core.encounters.EncounterEffect
import com.faultory.core.factorymap.MapBuilding
import com.faultory.core.factorymap.Stage
import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.EncounterCollection
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.repository.EditorJson
import com.faultory.editor.ui.tree.SelectionBus
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.test.fail

class ConditionFormTest {
    private lateinit var root: Path
    private lateinit var session: EditorSession

    @BeforeTest
    fun setUp() {
        SelectionBus.reset()
        root = EditorFixtures.copyToTempDir("condition-form-")
        session = EditorSession(AssetRepository(root), SelectionBus)
        session.create(EncounterCollection, "beat")
    }

    @AfterTest
    fun tearDown() {
        SelectionBus.reset()
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    private fun subtypes(serializer: KSerializer<*>): Map<String, SerialDescriptor> {
        val value = serializer.descriptor.getElementDescriptor(1)
        return (0 until value.elementsCount).associate { value.getElementName(it) to value.getElementDescriptor(it) }
    }

    private fun fieldNames(descriptor: SerialDescriptor) =
        (0 until descriptor.elementsCount).map(descriptor::getElementName)

    /** Gives [editor] a value other than its blank one; a new kind of editor fails here. */
    private fun edit(editor: PropertyEditor) {
        when (editor) {
            is StringEditor -> editor.value = "text"
            is IntEditor -> editor.value += 2
            is FloatEditor -> editor.value = 0.5f
            is EnumEditor -> editor.value = editor.options.last()
            is IdReferenceEditor -> editor.value = "some-id"
            is OptionalEditor -> assertTrue(editor.apply("text"))
            is DateEditor -> assertTrue(FormState().type(editor, "12-24"))
            is SealedEditor -> assertTrue(editor.select("never"))
            is SealedListEditor -> {
                editor.add()
                assertTrue(editor.items.last().select("never"))
            }
            else -> fail("The form cannot edit ${editor.fieldName}: $editor")
        }
    }

    private fun <T : Any> assertEveryTypeIsEditable(field: String, serializer: KSerializer<T>) {
        subtypes(serializer).forEach { (type, descriptor) ->
            // From a blank entry each time, so that no field carries over from the type before.
            val host = EncounterCollection.blank(session.document, "beat")
            session.update(EncounterCollection, "beat", host)
            val original = encode(host)
            val editors = ReflectionForm.editorsFor(EncounterDefinition.serializer(), host)
            val sealed = assertIs<SealedEditor>(editors.single { it.fieldName == field })

            sealed.select(type)
            assertEquals(type, sealed.type)
            assertEquals(fieldNames(descriptor), sealed.children.map { it.fieldName }, type)
            val blank = sealed.toJson().jsonObject
            sealed.children.forEach(::edit)
            val edited = sealed.toJson().jsonObject
            sealed.children.map { it.fieldName }.forEach {
                assertNotEquals(blank[it], edited[it], "$type.$it")
            }

            val committed = EditorJson.instance.decodeFromJsonElement(
                EncounterDefinition.serializer(),
                EditorCommitter.commit(editors, original),
            )
            session.update(EncounterCollection, "beat", committed)
            session.save()
            val saved = EncounterCollection.find(AssetRepository(root).load(), "beat")!!
            assertEquals(committed, saved, type)

            val reopened = ReflectionForm.editorsFor(EncounterDefinition.serializer(), saved)
            assertEquals(encode(saved), EditorCommitter.commit(reopened, encode(saved)), type)
        }
    }

    private fun encode(encounter: EncounterDefinition): JsonObject =
        EditorJson.instance.encodeToJsonElement(EncounterDefinition.serializer(), encounter).jsonObject

    @Test
    fun `every condition type can be created, edited and saved`() {
        assertTrue(subtypes(Condition.serializer()).size > 1)
        assertEveryTypeIsEditable("condition", Condition.serializer())
    }

    @Test
    fun `every encounter effect type can be created, edited and saved`() {
        assertTrue(subtypes(EncounterEffect.serializer()).size > 1)
        assertEveryTypeIsEditable("effect", EncounterEffect.serializer())
    }

    @Test
    fun `operands are added, nested, reordered and removed`() {
        val start = Condition.And(listOf(Condition.Never, Condition.Not(Condition.LevelCompleted("wheel-works"))))
        val host = EncounterDefinition("beat", start, EncounterEffect.MarkTriggered)
        val editors = ReflectionForm.editorsFor(EncounterDefinition.serializer(), host)
        val condition = editors.single { it.fieldName == "condition" } as SealedEditor
        val operands = condition.children.single() as SealedListEditor
        val level = (operands.items[1].children.single() as SealedEditor).children

        assertEquals(
            CatalogType.LEVEL,
            (level.single { it.fieldName == "levelId" } as IdReferenceEditor).catalogType,
        )
        operands.add()
        operands.items.last().select("or")
        (operands.items.last().children.single() as SealedListEditor).add()
        operands.move(2, 0)
        operands.removeAt(1)
        condition.select("xor")

        val committed = EditorJson.instance.decodeFromJsonElement(
            EncounterDefinition.serializer(),
            EditorCommitter.commit(editors, encode(host)),
        )
        assertEquals(
            Condition.Xor(
                listOf(
                    Condition.Or(listOf(Condition.Always)),
                    Condition.Not(Condition.LevelCompleted("wheel-works")),
                )
            ),
            committed.condition,
        )
    }

    @Test
    fun `an unfinished date is not taken`() {
        val date = DateEditor("from", "01-01")
        val state = FormState()

        state.type(date, "12-")

        assertEquals("01-01", date.value)
        assertTrue(state.isInvalid)
    }

    @Test
    fun `every condition field of the catalogs and the map has a type box`() {
        val document = session.document
        val machine = document.shopCatalog.machines.first().copy(
            recipe = MachineRecipe(emptyList(), "gear", 1f),
        )
        fun conditionEditor(editors: List<PropertyEditor>, name: String) =
            assertIs<SealedEditor>(editors.single { it.fieldName == name }, name)

        val level = ReflectionForm.editorsFor(document.levelCatalog.levels.first())
        conditionEditor(level, "unlockCondition")
        conditionEditor(level, "cleanerSpawnCondition")
        conditionEditor(ReflectionForm.editorsFor(document.shopCatalog.workers.first()), "unlockCondition")
        val machineEditors = ReflectionForm.editorsFor(machine)
        conditionEditor(machineEditors, "unlockCondition")
        val recipe = machineEditors.single { it.fieldName == "recipe" } as NullableEditor
        conditionEditor(recipe.children, "unlockCondition")
        val stage = EditorJson.instance.encodeToJsonElement(Stage.serializer(), Stage(Condition.Always)).jsonObject
        val stageOwners = listOf(MapBuilding.serializer().descriptor, Stage.serializer().descriptor)
        conditionEditor(ReflectionForm.editorsFrom(stageOwners, stage), "condition")
    }
}
