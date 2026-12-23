package com.faultory.editor.model

import com.badlogic.gdx.assets.AssetManager
import com.badlogic.gdx.files.FileHandle
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.CatalogTranslations
import com.faultory.core.i18n.SupportedLocale
import com.faultory.core.tutorial.HintCatalogAssetLoader
import com.faultory.core.tutorial.HintDefinition
import com.faultory.editor.EditorFixtures
import com.faultory.editor.backup.BackupBundle
import com.faultory.editor.repository.AssetPaths
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.repository.EditorJson
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.validation.Severity
import com.faultory.editor.validation.ValidationContext
import com.faultory.editor.validation.ValidationIssue
import com.faultory.editor.validation.ValidatorRegistry
import java.nio.file.Path
import java.util.Locale
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class HintEditingTest {
    private lateinit var tempRoot: Path
    private lateinit var session: EditorSession
    private val document get() = session.document
    private val levelId get() = document.levelCatalog.levels.first().id
    private val key = CatalogMessageKey.HINT_TEXT

    @BeforeTest
    fun setUp() {
        tempRoot = EditorFixtures.copyToTempDir("hint-editing-")
        session = EditorSession(AssetRepository(tempRoot))
    }

    @AfterTest
    fun tearDown() {
        EditorFixtures.projectOf(tempRoot).toFile().deleteRecursively()
    }

    @Test
    fun `a hint made in the editor reaches the game from the saved files`() {
        create("new-hint") { it.copy(levels = listOf(levelId)) }
        val lines = document.locales.locales().associateWith { "Line in ${it.toLanguageTag()}" }
        lines.forEach { (locale, line) -> say("new-hint", locale, line) }
        session.save()

        val file = FileHandle(tempRoot.resolve(AssetPaths.hintCatalog).toFile())
        val loader = HintCatalogAssetLoader { file }
        loader.loadAsync(AssetManager(), file.name(), file, null)
        val loaded = loader.loadSync(AssetManager(), file.name(), file, null)
        val texts = CatalogTranslations({ path ->
            tempRoot.resolve(path).takeIf { it.exists() }?.readText()
        })

        assertEquals(listOf(levelId), loaded.hints.single { it.id == "new-hint" }.levels)
        assertTrue(lines.size >= 2)
        SupportedLocale.load { path -> tempRoot.resolve(path).takeIf { it.exists() }?.readText() }
        lines.forEach { (locale, line) -> assertEquals(line, texts.resolve(key, "new-hint", locale)) }
    }

    @Test
    fun `rename and delete carry the texts of a hint`() {
        create("first") { it }
        say("first", english, "Look here.")

        assertIs<RenameResult.Success>(session.rename(AssetSelection.Hint("first"), "second"))
        assertEquals("Look here.", text("second"))
        assertEquals("", text("first"))

        assertIs<DeleteResult.Success>(session.delete(AssetSelection.Hint("second")))
        assertEquals("", text("second"))
        assertFalse(HintCollection.contains(document, "second"))
    }

    @Test
    fun `a duplicated hint has a new id and the same fields`() {
        create("first") { it.copy(priority = 3) }

        assertIs<DuplicateResult.Success>(session.duplicate(AssetSelection.Hint("first"), "second"))

        assertEquals(3, HintCollection.find(document, "second")!!.priority)
    }

    @Test
    fun `renaming and deleting a level updates the hints that name it`() {
        val level = levelId
        create("first") { it.copy(levels = listOf(level)) }
        val references = ReferenceIndex(document).findReferencesTo(AssetSelection.Level(level))
        assertTrue(references.any { it.source == AssetSelection.Hint("first") })

        session.rename(AssetSelection.Level(level), "renamed")
        assertEquals(listOf("renamed"), HintCollection.find(document, "first")!!.levels)

        session.delete(AssetSelection.Level("renamed"))
        assertEquals(emptyList(), HintCollection.find(document, "first")!!.levels)
    }

    @Test
    fun `validation reports duplicate ids and unknown levels as errors`() {
        create("first") { it.copy(levels = listOf("nowhere")) }
        assertEquals(listOf(Severity.ERROR), issuesOf("first").map { it.severity })

        session.edit { HintCollection.add(it, HintCollection.find(it, "first")!!.copy(levels = emptyList())) }

        assertTrue(issuesOf("first").any { it.severity == Severity.ERROR && "Duplicate" in it.message })
    }

    @Test
    fun `validation warns of a shared priority on a level and of a long text`() {
        create("first") { it.copy(levels = listOf(levelId), priority = 1000) }
        create("second") { it.copy(levels = listOf(levelId), priority = 1000) }
        say("first", english, "one two three four five six seven eight")
        assertEquals(listOf("priority"), issuesOf("first").map { it.fieldName })

        val other = document.locales.locales().last()
        say("first", other, "one two three four five six seven eight nine")

        val issues = issuesOf("first")
        assertEquals(listOf("priority", key.path), issues.map { it.fieldName })
        assertTrue(issues.all { it.severity == Severity.WARNING })
    }

    @Test
    fun `validation requires timings above zero`() {
        assertEquals(emptyList(), validate(AssetSelection.TutorialRoot))

        session.edit { it.copy(hintCatalog = it.hintCatalog.copy(quietSeconds = 0f, stepSeconds = -1f)) }

        val issues = validate(AssetSelection.TutorialRoot)
        assertEquals(listOf("quietSeconds", "stepSeconds"), issues.map { it.fieldName })
        assertTrue(issues.all { it.severity == Severity.ERROR })
    }

    @Test
    fun `a file that repeats a hint id opens, and a backup holds the hints`() {
        create("first") { it }
        session.edit { HintCollection.add(it, HintCollection.find(it, "first")!!) }
        session.save()

        val reopened = AssetRepository(tempRoot).load()
        val json = EditorJson.instance.encodeToString(BackupBundle.serializer(), BackupBundle(document = reopened))

        assertEquals(document.hintCatalog, BackupBundle.decode(json).document.hintCatalog)
    }

    private val english: Locale get() = document.locales.locales().first()

    private fun create(id: String, change: (HintDefinition) -> HintDefinition) {
        assertIs<CreateResult.Success>(session.create(HintCollection, id))
        session.update(HintCollection, id, change(HintCollection.find(document, id)!!))
    }

    private fun say(id: String, locale: Locale, line: String) {
        session.edit { it.copy(translations = it.translations.withValue(key, key.category, id, locale, line)) }
    }

    private fun text(id: String): String = document.translations.value(key, key.category, id, english)

    private fun issuesOf(id: String): List<ValidationIssue> = validate(AssetSelection.Hint(id))

    private fun validate(selection: AssetSelection): List<ValidationIssue> =
        ValidatorRegistry.validate(selection, ValidationContext(document, tempRoot, selection))
}
