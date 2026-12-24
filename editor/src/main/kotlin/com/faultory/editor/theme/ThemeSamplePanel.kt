package com.faultory.editor.theme

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Disposable
import com.badlogic.gdx.utils.GdxRuntimeException
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.theme.UiTheme
import com.faultory.core.theme.fontCharacters
import com.faultory.editor.i18n.InterfaceTextsPage
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.ui.inspector.WhitePixel
import com.kotcrab.vis.ui.widget.VisLabel
import com.kotcrab.vis.ui.widget.VisTable
import java.nio.file.Path
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isRegularFile

/** A panel, buttons and text in the theme's colours and font, as the game draws them. */
class ThemeSamplePanel(private val assetsRoot: Path) : Disposable {
    val actor = VisTable()

    private var font: BitmapFont? = null
    private var fontKey: Any? = null

    fun show(document: EditorDocument) {
        val theme = document.uiTheme
        val texts = sampleTexts(document)
        actor.clear()
        val font = fontFor(theme.font, texts)
        if (font == null) {
            actor.add(VisLabel("Cannot show the font '${theme.font.file}' at size ${theme.font.size}.")).pad(PAD)
            return
        }
        fun label(text: String, color: String) = Label(text, Label.LabelStyle(font, colorOf(color) ?: Color.CLEAR))
        fun button(fill: String, border: String) = VisTable().apply {
            background = fill(border)
            val face = VisTable()
            face.background = fill(fill)
            face.add(label(texts.first(), theme.hud.buttonText)).pad(PAD)
            add(face).pad(BORDER)
        }

        val panel = VisTable().apply { background = fill(theme.map.panel) }
        panel.add(label(texts.first(), theme.hud.titleText)).left().pad(PAD).row()
        texts.drop(1).forEach { panel.add(label(it, theme.accents.secondaryText)).left().pad(PAD).row() }
        val buttons = VisTable()
        buttons.add(button(theme.hud.button, theme.hud.buttonBorder)).pad(PAD)
        buttons.add(button(theme.hud.buttonHovered, theme.hud.buttonBorderHovered)).pad(PAD)
        buttons.add(button(theme.hud.buttonStart, theme.hud.buttonBorder)).pad(PAD)
        panel.add(buttons).left().row()

        val framed = VisTable().apply { background = fill(theme.map.panelBorder) }
        framed.add(panel).pad(BORDER)
        actor.left().add(framed).left().pad(PAD)
    }

    override fun dispose() {
        font?.dispose()
        font = null
        fontKey = null
    }

    /** One line per language, so that the sample shows each script. */
    private fun sampleTexts(document: EditorDocument): List<String> = document.locales.languages.map { language ->
        val greeting = InterfaceTextsPage.text(document, language.tag, UiMessageKey.FACTORY_MAP_CONFIRM)
        "${language.displayName}: $greeting 0123456789"
    }

    private fun fontFor(definition: UiTheme.Font, texts: List<String>): BitmapFont? {
        val file = fontFileIn(assetsRoot, definition.file)
        if (definition.size <= 0 || file?.isRegularFile() != true) return null
        val characters = fontCharacters(texts, FreeTypeFontGenerator.DEFAULT_CHARS)
        val key = listOf(file, file.getLastModifiedTime(), definition.size, characters)
        if (key == fontKey) return font
        dispose()
        font = generate(file, definition.size, characters)
        fontKey = key
        return font
    }

    private fun generate(file: Path, size: Int, characters: String): BitmapFont? = try {
        val generator = FreeTypeFontGenerator(Gdx.files.absolute(file.toString()))
        try {
            generator.generateFont(
                FreeTypeFontGenerator.FreeTypeFontParameter().also {
                    it.size = size
                    it.characters = characters
                }
            )
        } finally {
            generator.dispose()
        }
    } catch (failure: GdxRuntimeException) {
        Gdx.app.error("ThemeSamplePanel", "Cannot read the font '$file'", failure)
        null
    }

    private fun fill(color: String): Drawable =
        TextureRegionDrawable(WhitePixel.region).tint(colorOf(color) ?: Color.CLEAR)

    private companion object {
        const val PAD = 6f
        const val BORDER = 2f
    }
}
