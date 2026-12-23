package com.faultory.editor

import com.faultory.core.i18n.UiMessageKey
import com.faultory.editor.i18n.InterfaceTextsPage
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.inspector.Defaults
import com.faultory.editor.ui.inspector.ReflectionForm
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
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
    /** Content the editor cannot write yet. Take a file off when it can; never add one. */
    private val uneditable = setOf("hints.json", "interactions.json")

    @Test
    fun `the editor writes every content file of the game`() {
        val shipped = EditorFixtures.shippedAssets()
        val document = AssetRepository(shipped).load()
        val copy = createTempDirectory("editor-coverage-")
        try {
            AssetRepository(copy).write(document, document)

            val files = shipped.resolve("content").listDirectoryEntries().map { it.name }.toSet()
            val written = copy.resolve("content").listDirectoryEntries().map { it.name }.toSet()
            assertEquals(uneditable, files - written)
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
    fun `the interface texts page shows every text of every language`() {
        val document = AssetRepository(EditorFixtures.shippedAssets()).load()
        val keys = InterfaceTextsPage.groups.flatMap(InterfaceTextsPage::keysOf)

        assertEquals(UiMessageKey.entries.size, keys.size)
        document.locales.languages.forEach { language ->
            val missing = keys.filter { InterfaceTextsPage.text(document, language.tag, it).isEmpty() }
            assertEquals(emptyList(), missing, language.tag)
        }
    }

    private fun i18nFiles(assets: Path): Set<String> =
        (listOf(assets.resolve("i18n/locales.json")) + assets.resolve("i18n/ui").listDirectoryEntries())
            .filter { it.exists() }
            .map { assets.relativize(it).toString() }
            .toSet()

    /** A catalog or the map: each entry of its lists opens as a form of its own. */
    private fun checkPart(part: SerialDescriptor, seen: MutableSet<List<String>>) {
        assertEveryFieldHasAnEditor(listOf(part))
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
    private fun checkForm(chain: List<SerialDescriptor>, seen: MutableSet<List<String>>) {
        if (!seen.add(chain.map { it.serialName.removeSuffix("?") })) return
        assertEveryFieldHasAnEditor(chain)
        val form = chain.last()
        for (index in 0 until form.elementsCount) checkField(chain, form.getElementDescriptor(index), seen)
    }

    private fun checkField(chain: List<SerialDescriptor>, field: SerialDescriptor, seen: MutableSet<List<String>>) {
        when (field.kind) {
            StructureKind.CLASS -> checkForm(chain + field, seen)
            StructureKind.LIST -> checkField(chain, field.getElementDescriptor(0), seen)
            // A sealed subtype starts a new owner chain, as in the form.
            PolymorphicKind.SEALED -> Defaults.subtypes(field).values.forEach { checkForm(listOf(it), seen) }
            else -> Unit
        }
    }

    private fun assertEveryFieldHasAnEditor(chain: List<SerialDescriptor>) {
        val form = chain.last()
        val fields = (0 until form.elementsCount).map(form::getElementName)
        val editors = ReflectionForm.editorsFrom(chain, Defaults.defaultJsonObject(form))
        assertEquals(fields, editors.map { it.fieldName }, form.serialName)
    }
}
