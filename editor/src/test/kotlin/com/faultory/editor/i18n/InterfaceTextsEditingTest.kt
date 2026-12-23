package com.faultory.editor.i18n

import com.faultory.core.i18n.InterfaceTexts
import com.faultory.core.i18n.LocaleDefinition
import com.faultory.core.i18n.SupportedLocale
import com.faultory.core.i18n.UiMessageKey
import com.faultory.editor.EditorFixtures
import com.faultory.editor.backup.BackupService
import com.faultory.editor.model.AddLanguageResult
import com.faultory.editor.model.EditorSession
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.SelectionBus
import java.nio.file.Path
import java.util.Locale
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class InterfaceTextsEditingTest {
    private lateinit var root: Path
    private lateinit var session: EditorSession
    private val bus = SelectionBus

    @BeforeTest
    fun setUp() {
        bus.reset()
        root = EditorFixtures.copyToTempDir("editor-texts-")
        session = EditorSession(AssetRepository(root), bus)
    }

    @AfterTest
    fun tearDown() {
        bus.reset()
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    @Test
    fun `the page shows every key once`() {
        val shown = InterfaceTextsPage.groups.flatMap(InterfaceTextsPage::keysOf)

        assertEquals(UiMessageKey.entries.sortedBy { it.path }, shown.sortedBy { it.path })
        assertTrue("hud" in InterfaceTextsPage.groups)
    }

    @Test
    fun `an edited text is saved, and one undo reverts it`() {
        edit("ru", UiMessageKey.HUD_PAUSE, "Стоп")
        assertEquals("Стоп", text("ru", UiMessageKey.HUD_PAUSE))
        session.save()
        assertEquals("Стоп", text(AssetRepository(root), "ru", UiMessageKey.HUD_PAUSE))

        session.undo()

        assertEquals("Пауза", text("ru", UiMessageKey.HUD_PAUSE))
        assertFalse(session.history.canUndo)
    }

    @Test
    fun `an emptied text leaves its file`() {
        edit("ru", UiMessageKey.HUD_PAUSE, "")
        session.save()

        assertFalse("hud.pause" in root.resolve("i18n/ui/ru.json").readText())
    }

    @Test
    fun `an added language is in the game's cycle and shows the fallback texts`() {
        assertIs<AddLanguageResult.Success>(session.addLanguage("de", "Deutsch"))
        session.save()

        assertEquals("{}", root.resolve("i18n/ui/de.json").readText().trim())
        val reader = { path: String -> root.resolve(path).takeIf { it.exists() }?.readText() }
        SupportedLocale.load(reader)
        val german = Locale.forLanguageTag("de")
        assertEquals(german, SupportedLocale.next(Locale.forLanguageTag("ru")))
        assertEquals("Pause", InterfaceTexts(reader).resolve(UiMessageKey.HUD_PAUSE, german))
    }

    @Test
    fun `one undo removes an added language, and its file at the next save`() {
        val before = session.document
        session.addLanguage("de", "Deutsch")
        assertEquals(LocaleDefinition("de", "Deutsch"), session.document.locales.languages.last())
        session.save()

        session.undo()
        assertEquals(before, session.document)
        session.save()

        assertFalse(root.resolve("i18n/ui/de.json").exists())
        assertEquals(before, AssetRepository(root).load())
    }

    @Test
    fun `a malformed or existing tag and a blank name are refused`() {
        val before = session.document

        listOf("" to "x", "en_US" to "x", "en-us" to "x", "../de" to "x", "ru" to "x", "de" to " ")
            .forEach { (tag, name) ->
                assertIs<AddLanguageResult.Refused>(session.addLanguage(tag, name), "'$tag' '$name'")
            }

        assertEquals(before, session.document)
    }

    @Test
    fun `a language whose text file already exists is refused, so the file is not overwritten`() {
        root.resolve("i18n/ui/de.json").writeText("""{"hud.pause":"Halt"}""")

        assertIs<AddLanguageResult.Refused>(session.addLanguage("de", "Deutsch"))
    }

    @Test
    fun `backup and restore return the languages and the texts`() {
        session.addLanguage("de", "Deutsch")
        edit("de", UiMessageKey.HUD_PAUSE, "Halt")
        val saved = session.document
        val bundle = BackupService(session).exportToDefaultDirectory()
        session.undo()
        session.undo()
        session.save()

        BackupService(session).restore(bundle)

        assertEquals(saved, AssetRepository(root).load())
    }

    private fun edit(tag: String, key: UiMessageKey, value: String) {
        session.edit(AssetSelection.InterfaceTexts("hud")) { InterfaceTextsPage.withText(it, tag, key, value) }
    }

    private fun text(tag: String, key: UiMessageKey): String = InterfaceTextsPage.text(session.document, tag, key)

    private fun text(repository: AssetRepository, tag: String, key: UiMessageKey): String =
        InterfaceTextsPage.text(repository.load(), tag, key)
}
