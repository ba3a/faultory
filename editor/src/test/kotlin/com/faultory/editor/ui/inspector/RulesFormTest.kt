package com.faultory.editor.ui.inspector

import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.EditorSession
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** The rules that are authored data: the blueprint and map root forms edit them, one undo step each. */
class RulesFormTest {
    private lateinit var root: Path
    private lateinit var session: EditorSession
    private val state = FormState()
    private val blueprintKey = "shops/wheel-works.json"

    @BeforeTest
    fun setUp() {
        root = EditorFixtures.copyToTempDir("rules-form-")
        session = EditorSession(AssetRepository(root))
    }

    @AfterTest
    fun tearDown() {
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    @Test
    fun `one undo reverts an edit of the refund share`() {
        assertOneStep(AssetSelection.Blueprint(blueprintKey), "floorTuning", "shiftRefundShare") {
            session.document.blueprints.getValue(blueprintKey).floorTuning.shiftRefundShare
        }
    }

    @Test
    fun `one undo reverts an edit of the belt speed`() {
        assertOneStep(AssetSelection.MapRoot, "beltTilesPerSecond") { session.document.factoryMap.beltTilesPerSecond }
    }

    @Test
    fun `one undo reverts an edit of each return scene time`() {
        val times = listOf("moveSeconds", "starSeconds", "beltSeconds", "unlockSeconds", "holdSeconds")
        times.forEach { name ->
            assertOneStep(AssetSelection.MapRoot, "returnScene", name) { session.document.factoryMap.returnScene }
        }
    }

    private fun assertOneStep(selection: AssetSelection, vararg path: String, read: () -> Any) {
        val original = session.document
        val before = read()
        val bundle = requireNotNull(SelectionForms(session, state).build(selection))
        var editors = bundle.form.editors
        path.dropLast(1).forEach { name ->
            editors = (editors.single { it.fieldName == name } as ClassEditor).children
        }
        val editor = editors.single { it.fieldName == path.last() } as FloatEditor

        state.type(editor, "0.25")
        bundle.onChange()

        assertNotEquals(before, read())
        session.undo()
        assertEquals(original, session.document)
    }
}
