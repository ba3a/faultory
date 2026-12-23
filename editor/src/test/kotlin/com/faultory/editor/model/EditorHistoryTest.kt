package com.faultory.editor.model

import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.SupportedLocale
import com.faultory.editor.EditorFixtures
import com.faultory.editor.backup.BackupService
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.SelectionBus
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EditorHistoryTest {
    private lateinit var root: Path
    private lateinit var repository: AssetRepository
    private lateinit var session: EditorSession
    private val bus = SelectionBus
    private val blueprintKey = "shops/wheel-works.json"
    private val level = AssetSelection.Level("wheel-works")
    private val levelName = CatalogMessageKey.entries.first { it.category == "levels" }
    private val locale = SupportedLocale.all.first()

    @BeforeTest
    fun setUp() {
        bus.reset()
        root = EditorFixtures.copyToTempDir("editor-history-")
        repository = AssetRepository(root)
        session = EditorSession(repository, bus)
    }

    @AfterTest
    fun tearDown() {
        bus.reset()
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    @Test
    fun `undo and redo revert a form edit`() {
        val original = session.document

        setSaleValue(99)
        val edited = session.document

        session.undo()
        assertEquals(original, session.document)
        assertFalse(session.isDirty)
        session.redo()
        assertEquals(edited, session.document)
        assertTrue(session.isDirty)
    }

    @Test
    fun `a level rename and its cascade are one step`() {
        translate("Wheel Works")
        val original = session.document
        bus.select(level)

        session.rename(level, "wheels")
        bus.select(AssetSelection.Level("wheels"))
        val renamed = session.document

        session.undo()
        assertEquals(original, session.document)
        assertEquals(level, bus.current)
        session.redo()
        assertEquals(renamed, session.document)
        assertEquals(AssetSelection.Level("wheels"), bus.current)
    }

    @Test
    fun `undo reverts a delete with its cascade and restores the selection`() {
        val original = session.document
        val machine = AssetSelection.Machine("wheel-press")
        bus.select(machine)

        session.delete(machine)
        bus.select(null)

        session.undo()
        assertEquals(original, session.document)
        assertEquals(machine, bus.current)
        session.redo()
        assertTrue(session.document.shopCatalog.machines.isEmpty())
        assertNull(bus.current)
    }

    @Test
    fun `undo and redo revert a translation edit`() {
        translate("Wheel Works")

        session.undo()
        assertEquals("", translation())
        session.redo()
        assertEquals("Wheel Works", translation())
    }

    @Test
    fun `consecutive edits of one field are one step`() {
        val original = session.document
        val field = Any()

        listOf(1, 12, 123).forEach { value -> session.history.continuing(field) { setSaleValue(value) } }
        session.undo()

        assertEquals(original, session.document)
        assertFalse(session.history.canUndo)
    }

    @Test
    fun `a field left and entered again starts a new step`() {
        val field = Any()
        session.history.continuing(field) { setSaleValue(1) }
        session.history.endEdit()
        session.history.continuing(field) { setSaleValue(2) }

        session.undo()

        assertEquals(1, saleValue())
    }

    @Test
    fun `an edit of another field ends the step`() {
        val first = Any()
        session.history.continuing(first) { setSaleValue(1) }
        session.history.continuing(Any()) { setSaleValue(2) }
        session.history.continuing(first) { setSaleValue(3) }

        session.undo()

        assertEquals(2, saleValue())
    }

    @Test
    fun `a gesture is one step and the next gesture another`() {
        val original = saleValue()
        session.history.beginGesture()
        setSaleValue(1)
        setSaleValue(2)
        session.history.endGesture()
        session.history.beginGesture()
        setSaleValue(3)
        session.history.endGesture()

        session.undo()
        assertEquals(2, saleValue())
        session.undo()
        assertEquals(original, saleValue())
    }

    @Test
    fun `a gesture stays one step when the selection changes and the open edit ends`() {
        val original = session.document
        session.history.beginGesture()
        setSaleValue(1)
        bus.select(level)
        session.history.endEdit()
        setSaleValue(2)
        session.history.endGesture()

        session.undo()

        assertEquals(original, session.document)
        assertFalse(session.history.canUndo)
    }

    @Test
    fun `a gesture that creates an entry and then edits is one step`() {
        val original = session.document
        session.history.beginGesture()
        session.create(ProductCollection, "gesture-product")
        session.history.endEdit()
        val created = session.document.shopCatalog.products.first { it.id == "gesture-product" }
        session.update(ProductCollection, created.id, created.copy(saleValue = 7))
        session.history.endGesture()

        session.undo()

        assertEquals(original, session.document)
        assertFalse(session.history.canUndo)
    }

    @Test
    fun `a new edit drops the redo steps`() {
        setSaleValue(1)
        session.undo()
        setSaleValue(2)

        assertFalse(session.history.canRedo)
    }

    @Test
    fun `saving keeps the history and dirty compares with the saved document`() {
        setSaleValue(99)
        session.save()
        assertFalse(session.isDirty)

        session.undo()
        assertTrue(session.isDirty)
        session.redo()
        assertFalse(session.isDirty)
    }

    @Test
    fun `an undone delete leaves the files on disk correct after save`() {
        translate("Wheel Works")
        session.save()
        val blueprintFile = root.resolve(blueprintKey)
        val translationFile = root.resolve("i18n/levels/wheel-works.${locale.toLanguageTag()}.json")

        session.delete(AssetSelection.Blueprint(blueprintKey))
        session.delete(level)
        session.undo()
        session.undo()
        session.save()

        assertTrue(blueprintFile.exists() && translationFile.exists())
    }

    @Test
    fun `a delete undone after it was saved writes the files back`() {
        translate("Wheel Works")
        session.save()
        val original = session.document
        val translationFile = root.resolve("i18n/levels/wheel-works.${locale.toLanguageTag()}.json")

        session.delete(AssetSelection.Blueprint(blueprintKey))
        session.delete(level)
        session.save()
        assertFalse(root.resolve(blueprintKey).exists())
        assertFalse(translationFile.exists())

        session.undo()
        session.undo()
        session.save()

        assertEquals(original, repository.load())
    }

    @Test
    fun `restoring a backup clears the history`() {
        val backup = BackupService(session).exportToDefaultDirectory()
        setSaleValue(99)

        BackupService(session).restore(backup)

        assertFalse(session.history.canUndo)
        assertFalse(session.history.canRedo)
        assertFalse(session.isDirty)
    }

    @Test
    fun `restoring a backup brings its translations back`() {
        translate("Saved")
        session.save()
        val backup = BackupService(session).exportToDefaultDirectory()
        translate("Unsaved")

        BackupService(session).restore(backup)

        assertEquals("Saved", translation())
        assertEquals(session.document, repository.load())
    }

    private fun saleValue(): Int = session.document.shopCatalog.products.single().saleValue

    private fun setSaleValue(value: Int) {
        val product = session.document.shopCatalog.products.single()
        session.update(ProductCollection, product.id, product.copy(saleValue = value))
    }

    private fun translate(value: String) {
        session.edit { document ->
            document.copy(
                translations = document.translations.withValue(levelName, "levels", level.id, locale, value)
            )
        }
    }

    private fun translation(): String =
        session.document.translations.value(levelName, "levels", level.id, locale)
}
