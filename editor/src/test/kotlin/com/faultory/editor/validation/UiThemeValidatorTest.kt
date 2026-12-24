package com.faultory.editor.validation

import com.faultory.core.theme.UiTheme
import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class UiThemeValidatorTest {
    private val shipped: Path = EditorFixtures.shippedAssets()
    private val document = AssetRepository(shipped).load()

    private fun issues(document: EditorDocument, assets: Path = shipped): List<ValidationIssue> =
        ValidatorRegistry.validate(
            AssetSelection.InterfaceTheme,
            ValidationContext(document, assets, AssetSelection.InterfaceTheme)
        )

    private fun withTheme(change: (UiTheme) -> UiTheme) = document.copy(uiTheme = change(document.uiTheme))

    @Test
    fun `the shipped theme and font have no findings`() {
        assertEquals(emptyList(), issues(document))
    }

    @Test
    fun `a malformed colour, a size not above 0 and a missing font file are errors`() {
        val broken = withTheme {
            it.copy(
                hud = it.hud.copy(band = "blue"),
                map = it.map.copy(roofs = listOf("#123456", "#1")),
                font = UiTheme.Font(file = "fonts/none.ttf", size = 0)
            )
        }

        val found = issues(broken)

        assertEquals(listOf("map.roofs.1", "hud.band", "font.size", "font.file"), found.map { it.fieldName })
        assertEquals(setOf(Severity.ERROR), found.map { it.severity }.toSet())
    }

    @Test
    fun `a font file text that is not a path is a missing file`() {
        val found = issues(withTheme { it.copy(font = it.font.copy(file = "fonts/?")) })

        assertEquals("The font file 'fonts/?' is missing", found.single().message)
    }

    @Test
    fun `a file that is not a font is an error`() {
        val project = EditorFixtures.copyToTempDir("theme-validator-")
        project.resolve("broken.ttf").writeText("not a font")

        val found = issues(withTheme { it.copy(font = it.font.copy(file = "broken.ttf")) }, project)

        assertEquals(Severity.ERROR, found.single().severity)
        EditorFixtures.projectOf(project).toFile().deleteRecursively()
    }

    @Test
    fun `characters that the font lacks are a warning that names them`() {
        val tag = document.locales.fallback
        val texts = document.interfaceTexts.getValue(tag) + ("extra" to "\uE000")

        val found = issues(document.copy(interfaceTexts = document.interfaceTexts + (tag to texts)))

        assertEquals(Severity.WARNING, found.single().severity)
        assertEquals("The font lacks 1 characters of the texts, such as \uE000", found.single().message)
    }
}
