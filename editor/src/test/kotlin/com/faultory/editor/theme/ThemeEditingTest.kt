package com.faultory.editor.theme

import com.badlogic.gdx.graphics.Color
import com.faultory.core.assets.AssetPaths
import com.faultory.core.theme.UiTheme
import com.faultory.core.theme.readUiTheme
import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.CatalogCollection
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.model.SceneryKind
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.inspector.FormState
import com.faultory.editor.ui.inspector.PropertyEditor
import com.faultory.editor.ui.inspector.ClassEditor
import com.faultory.editor.ui.inspector.SelectionForms
import com.faultory.editor.ui.inspector.StringEditor
import com.faultory.editor.ui.inspector.StringListEditor
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.SelectionBus
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThemeEditingTest {
    private lateinit var root: Path
    private lateinit var session: EditorSession

    @BeforeTest
    fun setUp() {
        SelectionBus.reset()
        root = EditorFixtures.copyToTempDir("theme-editing-")
        session = EditorSession(AssetRepository(root), SelectionBus)
    }

    @AfterTest
    fun tearDown() {
        SelectionBus.reset()
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    private fun form(selection: AssetSelection) =
        requireNotNull(SelectionForms(session, FormState()).build(selection))

    private fun List<PropertyEditor>.colorsIn(): List<PropertyEditor> = flatMap { editor ->
        when {
            editor is ClassEditor -> editor.children.colorsIn()
            editor is StringEditor && editor.isColor -> listOf(editor)
            editor is StringListEditor && editor.isColor -> listOf(editor)
            else -> emptyList()
        }
    }

    @Test
    fun `a colour changed and saved is the one the game reads at its next start`() {
        val bundle = form(AssetSelection.InterfaceTheme)
        val hud = bundle.form.editors.filterIsInstance<ClassEditor>().single { it.fieldName == "hud" }
        hud.children.filterIsInstance<StringEditor>().single { it.fieldName == "band" }.value = "#102030"
        bundle.onChange()
        session.save()

        val read = readUiTheme({ root.resolve(it).readText() })

        assertEquals("#102030", read.hud.band)
        assertEquals(UiTheme().copy(hud = UiTheme().hud.copy(band = "#102030")), read)
        assertTrue(root.resolve(AssetPaths.uiTheme).readText().contains("\"size\": 16"))
    }

    @Test
    fun `every colour of the theme has a colour field, the roofs included, and the font has none`() {
        val colors = form(AssetSelection.InterfaceTheme).form.editors.colorsIn()

        val roofs = colors.filterIsInstance<StringListEditor>().single()
        assertEquals("roofs", roofs.fieldName)
        assertEquals(session.document.uiTheme.map.roofs, roofs.values)
        assertTrue(colors.none { it.fieldName == "file" })
    }

    @Test
    fun `one undo reverts a picked colour of a terrain, an actor and a prop`() {
        val selections = listOf(
            create(SceneryKind.TERRAIN.collection) { AssetSelection.Scenery(SceneryKind.TERRAIN, it) },
            create(MapElementKind.ACTOR.collection) { AssetSelection.MapElement(MapElementKind.ACTOR, it) },
            create(MapElementKind.PROP.collection) { AssetSelection.MapElement(MapElementKind.PROP, it) },
        )

        selections.forEach { selection ->
            val before = session.document
            val bundle = form(selection)
            val field = bundle.form.editors.colorsIn().single() as StringEditor
            session.history.endEdit()
            field.value = colorText(Color.valueOf("12345678"))
            bundle.onChange()
            assertTrue(session.document != before, "$selection")

            session.undo()

            assertEquals(before, session.document, "$selection")
        }
    }

    private fun create(
        collection: CatalogCollection<*>,
        selection: (String) -> AssetSelection,
    ): AssetSelection {
        val id = "picked-${collection.hashCode()}"
        session.create(collection, id)
        return selection(id)
    }

    @Test
    fun `a picked colour is written as hex with its alpha only when it is not opaque`() {
        assertEquals("#FF0000", colorText(Color.RED))
        assertEquals("#0F121780", colorText(Color(0x0F121780)))
        (0..255).forEach { assertEquals("#%02X0000".format(it), colorText(Color(it / 255f, 0f, 0f, 1f))) }
    }

    @Test
    fun `a half-typed theme colour does not break what the previews draw`() {
        session.edit {
            val theme = it.uiTheme
            it.copy(uiTheme = theme.copy(scenery = theme.scenery.copy(wall = "#4A", missingTerrain = "")))
        }

        assertEquals(UiTheme.Scenery(), session.document.sceneryContent().colors)
    }
}
