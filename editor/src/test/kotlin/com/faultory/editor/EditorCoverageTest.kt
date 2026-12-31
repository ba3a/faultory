package com.faultory.editor

import com.faultory.core.content.LevelWave
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.VisitorGroup
import com.faultory.core.content.WaveContent
import com.faultory.core.content.WorkerRole
import com.faultory.core.content.WorkerRoleProfile
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.shop.FloorTuning
import com.faultory.editor.i18n.InterfaceTextsPage
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.inspector.Defaults
import com.faultory.editor.ui.inspector.ReflectionForm
import com.faultory.editor.repository.EditorJson
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Whatever the game reads as content, the editor can edit. */
class EditorCoverageTest {
    @Test
    fun `the editor writes every content file of the game`() {
        val shipped = EditorFixtures.shippedAssets()
        val document = AssetRepository(shipped).load()
        val copy = createTempDirectory("editor-coverage-")
        try {
            AssetRepository(copy).write(document, document)

            val files = shipped.resolve("content").listDirectoryEntries().map { it.name }.toSet()
            val written = copy.resolve("content").listDirectoryEntries().map { it.name }.toSet()
            assertEquals(files, written)
            assertEquals(i18nFiles(shipped), i18nFiles(copy))
        } finally {
            copy.toFile().deleteRecursively()
        }
    }

    @Test
    fun `every field of the document has an editor`() {
        val seen = mutableSetOf<List<String>>()
        val document = EditorDocument.serializer().descriptor
        for (index in 0 until document.elementsCount) {
            // Texts have a dialog or a page of their own instead of a form.
            if (document.getElementName(index) in setOf("translations", "interfaceTexts")) continue
            val part = document.getElementDescriptor(index)
            if (part.kind == StructureKind.MAP) {
                checkForm(listOf(part.getElementDescriptor(1)), seen)
            } else {
                checkPart(part, seen)
            }
        }
        assertTrue(seen.size > 1)
    }

    /** The interface texts have their own page in place of a form. */
    @Test
    fun `the interface texts page shows every text of the fallback language`() {
        val document = AssetRepository(EditorFixtures.shippedAssets()).load()
        val keys = InterfaceTextsPage.groups.flatMap(InterfaceTextsPage::keysOf)

        assertEquals(UiMessageKey.entries.size, keys.size)
        val missing = keys.filter { InterfaceTextsPage.text(document, document.locales.fallback, it).isEmpty() }
        assertEquals(emptyList(), missing)
    }

    /** A form that starts a field at zero tells the author that zero is what the game would use. */
    @Test
    fun `a new value starts with every default of its class`() {
        val wave = Defaults.defaultJsonObject(LevelWave.serializer().descriptor)
        val expected = LevelWave("", 0f, content = WaveContent.Visitors(emptyList()))
        assertEquals(expected.warningSeconds, floatOf(wave, "warningSeconds"))
        val group = Defaults.defaultJsonObject(VisitorGroup.serializer().descriptor)
        assertEquals(VisitorGroup("", doorId = "").count, floatOf(group, "count").toInt())
        val tuning = EditorJson.instance.encodeToJsonElement(FloorTuning.serializer(), FloorTuning())
        assertEquals(tuning, Defaults.defaultJsonObject(FloorTuning.serializer().descriptor))
        val role = WorkerRoleProfile(WorkerRole.entries.first(), taskDurationSeconds = 0f)
        assertEquals(
            EditorJson.instance.encodeToJsonElement(WorkerRoleProfile.serializer(), role),
            Defaults.defaultJsonObject(WorkerRoleProfile.serializer().descriptor)
        )
    }

    private fun floatOf(json: JsonObject, name: String): Float = json.getValue(name).jsonPrimitive.float

    private fun i18nFiles(assets: Path): Set<String> =
        (listOf(assets.resolve("i18n/locales.json")) + assets.resolve("i18n/ui").listDirectoryEntries())
            .filter { it.exists() }
            .map { assets.relativize(it).toString() }
            .toSet()

    /** A catalog or the map: each entry of its lists opens as a form of its own. */
    private fun checkPart(part: SerialDescriptor, seen: MutableSet<List<String>>) {
        assertEveryFieldHasAnEditor(listOf(part), newValueOf(part))
        for (index in 0 until part.elementsCount) {
            val field = part.getElementDescriptor(index)
            if (field.kind == StructureKind.LIST) {
                checkForm(listOf(field.getElementDescriptor(0)), seen)
            } else {
                checkField(listOf(part), field, seen)
            }
        }
    }

    /** The class at the end of [chain], which holds the classes the form opened on the way to it. */
    private fun checkForm(
        chain: List<SerialDescriptor>,
        seen: MutableSet<List<String>>,
        newValue: () -> JsonObject = { newValueOf(chain.last()) }
    ) {
        if (!seen.add(chain.map { it.serialName.removeSuffix("?") })) return
        assertEveryFieldHasAnEditor(chain, newValue())
        val form = chain.last()
        for (index in 0 until form.elementsCount) checkField(chain, form.getElementDescriptor(index), seen)
    }

    private fun checkField(chain: List<SerialDescriptor>, field: SerialDescriptor, seen: MutableSet<List<String>>) {
        when (field.kind) {
            StructureKind.CLASS -> checkForm(chain + field, seen)
            StructureKind.LIST -> checkField(chain, field.getElementDescriptor(0), seen)
            // A sealed subtype starts a new owner chain, as in the form.
            PolymorphicKind.SEALED -> Defaults.subtypes(field).forEach { (type, subtype) ->
                checkForm(listOf(subtype), seen) { Defaults.blank(field, type) }
            }
            else -> Unit
        }
    }

    private fun assertEveryFieldHasAnEditor(chain: List<SerialDescriptor>, newValue: JsonObject) {
        val form = chain.last()
        val fields = (0 until form.elementsCount).map(form::getElementName)
        val editors = ReflectionForm.editorsFrom(chain, newValue)
        assertEquals(fields, editors.map { it.fieldName }, form.serialName)
    }

    /** A machine without a recipe is not a value yet; a new one comes from a template. */
    private fun newValueOf(form: SerialDescriptor): JsonObject =
        if (form.serialName == MachineSpec.serializer().descriptor.serialName) {
            val camera = MachineSpec(
                id = "",
                level = 1,
                type = MachineType.SECURITY_CAMERA,
                manuality = Manuality.HUMAN_OPERATED,
                skin = "",
                installCost = 0,
                operationDurationSeconds = 0f
            )
            EditorJson.instance.encodeToJsonElement(MachineSpec.serializer(), camera).jsonObject
        } else {
            Defaults.defaultJsonObject(form)
        }
}
