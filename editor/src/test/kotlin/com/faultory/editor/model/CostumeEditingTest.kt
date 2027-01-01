package com.faultory.editor.model

import com.faultory.core.content.CostumeDefinition
import com.faultory.core.content.FixtureProfile
import com.faultory.core.content.MachineSlotSpec
import com.faultory.core.content.MachineSlotType
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.encounters.Condition
import com.faultory.core.shop.Orientation
import com.faultory.editor.EditorFixtures
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.validation.ValidationContext
import com.faultory.editor.validation.ValidatorRegistry
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The costumes of the shop catalog, and the one item that a guard operates. */
class CostumeEditingTest {
    private lateinit var tempRoot: Path
    private lateinit var session: EditorSession
    private val document get() = session.document

    @BeforeTest
    fun setUp() {
        tempRoot = EditorFixtures.copyToTempDir("costume-editing-")
        session = EditorSession(AssetRepository(tempRoot))
        assertIs<CreateResult.Success>(session.create(CostumeCollection, "robot"))
        assertIs<CreateResult.Success>(session.create(NamedConditionCollection, "unlocked"))
        edit { it.copy(unlockCondition = Condition.Ref("unlocked")) }
    }

    @AfterTest
    fun tearDown() {
        EditorFixtures.projectOf(tempRoot).toFile().deleteRecursively()
    }

    private fun edit(change: (CostumeDefinition) -> CostumeDefinition) =
        session.update(CostumeCollection, "robot", change(costume("robot")))

    private fun costume(id: String): CostumeDefinition = CostumeCollection.find(document, id)!!

    @Test
    fun `a costume survives a save`() {
        edit { it.copy(price = 20, speedFactor = 0.7f) }
        session.save()

        assertEquals(document.shopCatalog.costumes, AssetRepository(tempRoot).load().shopCatalog.costumes)
    }

    @Test
    fun `a costume takes a new name, a copy and a delete`() {
        assertIs<RenameResult.Success>(session.rename(AssetSelection.Costume("robot"), "android"))
        assertIs<DuplicateResult.Success>(session.duplicate(AssetSelection.Costume("android"), "other"))
        assertEquals(listOf("android", "other"), CostumeCollection.ids(document))

        assertIs<DeleteResult.Success>(session.delete(AssetSelection.Costume("android")))
        assertEquals(listOf("other"), CostumeCollection.ids(document))
    }

    @Test
    fun `the unlock condition of a costume follows its named condition`() {
        val references = ReferenceIndex(document).findReferencesTo(AssetSelection.NamedCondition("unlocked"))
        assertEquals(listOf<AssetSelection>(AssetSelection.Costume("robot")), references.map { it.source })

        assertIs<RenameResult.Success>(session.rename(AssetSelection.NamedCondition("unlocked"), "open"))

        assertEquals(Condition.Ref("open"), costume("robot").unlockCondition)
    }

    @Test
    fun `validation reports what is wrong with a costume`() {
        assertEquals(emptyList(), issueFields(AssetSelection.Costume("robot")))
        edit { it.copy(price = -1, speedFactor = 0f, unlockCondition = Condition.Ref("nowhere")) }

        assertEquals(
            listOf("price", "speedFactor", "unlockCondition"),
            issueFields(AssetSelection.Costume("robot")).map { it?.substringBefore('.') }
        )
    }

    @Test
    fun `a paperwork desk needs an operator and a place for them`() {
        val guard = document.shopCatalog.workers.first().id
        val desk = MachineSpec(
            id = "desk",
            level = 1,
            type = MachineType.FIXTURE,
            manuality = Manuality.HUMAN_OPERATED,
            skin = "desk",
            installCost = 50,
            operationDurationSeconds = 1f,
            slots = listOf(MachineSlotSpec(0, 0, Orientation.SOUTH, MachineSlotType.OPERATOR)),
            minimumOperatorWorkerIds = listOf(guard),
            fixtureProfile = FixtureProfile.PaperworkDesk()
        )
        val cases = mapOf(
            desk to emptyList(),
            desk.copy(slots = emptyList()) to listOf("slots"),
            desk.copy(minimumOperatorWorkerIds = emptyList()) to listOf("minimumOperatorWorkerIds"),
            desk.copy(manuality = Manuality.AUTOMATIC) to listOf("manuality"),
            desk.copy(fixtureProfile = FixtureProfile.PaperworkDesk(formSeconds = 0f)) to
                listOf("fixtureProfile.formSeconds")
        )
        for ((machine, fields) in cases) {
            session.edit { MachineCollection.add(MachineCollection.remove(it, "desk"), machine) }
            assertEquals(fields, issueFields(AssetSelection.Machine("desk")))
        }
    }

    private fun issueFields(selection: AssetSelection): List<String?> =
        ValidatorRegistry.validate(selection, ValidationContext(document, tempRoot, selection)).map { it.fieldName }
}
