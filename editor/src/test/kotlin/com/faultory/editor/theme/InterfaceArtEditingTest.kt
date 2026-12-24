package com.faultory.editor.theme

import com.faultory.core.graphics.SkinActionCatalog
import com.faultory.core.graphics.SpriteKind
import com.faultory.core.theme.UiSlot
import com.faultory.core.theme.UiTheme
import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.EditorSession
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.inspector.ClassEditor
import com.faultory.editor.ui.inspector.FormState
import com.faultory.editor.ui.inspector.IntEditor
import com.faultory.editor.ui.inspector.OptionalEditor
import com.faultory.editor.ui.inspector.PropertyEditor
import com.faultory.editor.ui.inspector.SelectionForms
import com.faultory.editor.ui.inspector.animations.AnimationTargets
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.SelectionBus
import com.faultory.editor.validation.UiThemeValidator
import com.faultory.editor.validation.ValidationContext
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class InterfaceArtEditingTest {
    private lateinit var root: Path
    private lateinit var session: EditorSession

    @BeforeTest
    fun setUp() {
        SelectionBus.reset()
        root = EditorFixtures.copyToTempDir("interface-art-")
        session = EditorSession(AssetRepository(root), SelectionBus)
    }

    @AfterTest
    fun tearDown() {
        SelectionBus.reset()
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    private fun List<PropertyEditor>.classNamed(name: String): List<PropertyEditor> =
        filterIsInstance<ClassEditor>().single { it.fieldName == name }.children

    private fun edit(change: (art: List<PropertyEditor>) -> Unit) {
        val bundle = requireNotNull(SelectionForms(session, FormState()).build(AssetSelection.InterfaceTheme))
        change(bundle.form.editors.classNamed("art"))
        session.history.endEdit()
        bundle.onChange()
    }

    private fun targets() = AnimationTargets.forSelection(
        selection = AssetSelection.InterfaceTheme,
        catalog = session.document.shopCatalog,
        blueprints = session.document.blueprints,
        theme = session.document.uiTheme,
    )

    private fun List<PropertyEditor>.nameSkin(skinId: String) {
        filterIsInstance<OptionalEditor>().single { it.fieldName == "skin" }.value = skinId
    }

    @Test
    fun `every slot can name a skin, which gets an animation grid`() {
        edit { art -> UiSlot.entries.forEach { art.classNamed(it.label).nameSkin("ui_${it.label}") } }

        assertEquals(UiSlot.entries.map { "ui_${it.label}" }, targets().map { it.skinId })
        targets().forEach {
            assertEquals(SkinActionCatalog.ui, it.actions)
            assertEquals(SpriteKind.UI, it.kind)
        }
    }

    @Test
    fun `slots that share a skin share its grid`() {
        edit { art ->
            art.classNamed("panel").nameSkin("ui_frame")
            art.classNamed("card").nameSkin("ui_frame")
        }

        assertEquals(listOf("ui_frame (panel, card)"), targets().map { it.label })
    }

    @Test
    fun `one undo reverts a slot edit and an inset edit`() {
        val before = session.document

        edit { art -> art.classNamed("panel").nameSkin("ui_panel") }
        val named = session.document
        edit { art ->
            art.classNamed("panel").classNamed("insets").filterIsInstance<IntEditor>()
                .single { it.fieldName == "left" }.value = 4
        }
        assertEquals(4, session.document.uiTheme.art.panel.insets.left)

        session.undo()
        assertEquals(named, session.document)
        session.undo()
        assertEquals(before, session.document)
    }

    private fun issues(art: UiTheme.Art) = UiThemeValidator.validate(
        AssetSelection.InterfaceTheme,
        ValidationContext(
            session.document.copy(uiTheme = session.document.uiTheme.copy(art = art)),
            root,
            AssetSelection.InterfaceTheme,
        ),
    ).filter { it.fieldName.orEmpty().startsWith("art.") }.map { it.message }

    @Test
    fun `negative insets and insets larger than the frame are errors`() {
        root.resolve("skins").createDirectories()
        root.resolve("textures").createDirectories()
        root.resolve("skins/ui_panel.json").writeText(
            """{"atlas": "textures/ui_panel.atlas", "actions": {"idle": {"frames": {"SOUTH": ["frame"]}}}}""",
        )
        root.resolve("textures/ui_panel.atlas").writeText(
            "ui_panel.png\nsize: 16, 8\nfilter: Nearest, Nearest\nframe\nbounds: 0, 0, 16, 8\n",
        )
        fun panel(insets: UiTheme.Insets) = UiTheme.Art(panel = UiTheme.NinePatch("ui_panel", insets))

        assertEquals(emptyList(), issues(panel(UiTheme.Insets(8, 8, 4, 4))))
        assertEquals(
            listOf("panel: insets must not be negative"),
            issues(panel(UiTheme.Insets(left = -1))),
        )
        assertEquals(
            listOf(
                "panel: left and right insets are wider than the 16 px frame",
                "panel: top and bottom insets are taller than the 8 px frame",
            ),
            issues(panel(UiTheme.Insets(9, 8, 5, 4))),
        )
    }
}
