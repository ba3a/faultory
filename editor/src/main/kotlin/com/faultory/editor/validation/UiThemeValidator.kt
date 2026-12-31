package com.faultory.editor.validation

import com.faultory.core.scenery.SceneryColor
import com.faultory.core.theme.colorTexts
import com.faultory.core.theme.textCharacters
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.theme.fontFileIn
import com.faultory.editor.ui.tree.AssetSelection
import java.awt.FontFormatException
import java.io.IOException
import java.nio.file.Path
import java.awt.Font as AwtFont
import kotlin.io.path.isRegularFile

private const val NAMED_CHARACTERS = 10

/** The game starts with the theme, and its font has a glyph for every text of every language. */
object UiThemeValidator : Validator<AssetSelection.InterfaceTheme> {
    override fun validate(
        selection: AssetSelection.InterfaceTheme,
        context: ValidationContext,
    ): List<ValidationIssue> {
        val theme = context.document.uiTheme
        val colors = theme.colorTexts().filterValues { SceneryColor.parseOrNull(it) == null }
            .map { (path, text) -> error("$path: '$text' must be #RRGGBB or #RRGGBBAA", path) }
        return colors + insetIssues(theme.art, context.assetsRoot) +
            listOfNotNull(
                error("map.roofs must name a colour", "map.roofs").takeIf { theme.map.roofs.isEmpty() },
                error("font.size must be above 0", "font.size").takeIf { theme.font.size <= 0 },
                error("font.largeSize must be above 0", "font.largeSize").takeIf { theme.font.largeSize <= 0 },
                fontIssue(fontFileIn(context.assetsRoot, theme.font.file), context.document)
            )
    }

    /** Reads the font with AWT, which needs no GL context. */
    private fun fontIssue(file: Path?, document: EditorDocument): ValidationIssue? {
        val path = document.uiTheme.font.file
        if (path.isBlank() || file?.isRegularFile() != true) {
            return error("The font file '$path' is missing", "font.file")
        }
        val font = try {
            AwtFont.createFont(AwtFont.TRUETYPE_FONT, file.toFile())
        } catch (_: FontFormatException) {
            return error("'$path' is not a font", "font.file")
        } catch (_: IOException) {
            return error("'$path' cannot be read", "font.file")
        }
        val missing = textCharacters(textsOf(document)).filterNot(font::canDisplay).sorted()
        if (missing.isEmpty()) return null
        val named = missing.take(NAMED_CHARACTERS).joinToString(" ")
        return ValidationIssue(
            Severity.WARNING,
            "The font lacks ${missing.size} characters of the texts, such as $named",
            fieldName = "font.file"
        )
    }

    private fun textsOf(document: EditorDocument): List<String> =
        (document.interfaceTexts.values + document.translations.bundles.values).flatMap { it.values }

    private fun error(message: String, field: String) = ValidationIssue(Severity.ERROR, message, fieldName = field)
}
