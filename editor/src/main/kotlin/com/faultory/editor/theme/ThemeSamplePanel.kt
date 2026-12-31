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
import com.faultory.core.theme.interfaceFontParameter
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

    private var fonts: Pair<BitmapFont, BitmapFont>? = null
    private var fontKey: Any? = null

    fun show(document: EditorDocument) {
        val theme = document.uiTheme
        val texts = sampleTexts(document)
        actor.clear()
        val sizes = fontsFor(theme.font, texts)
        if (sizes == null) {
            val (file, size, largeSize) = theme.font
            actor.add(VisLabel("Cannot show the font '$file' at sizes $size and $largeSize.")).pad(PAD)
            return
        }
        val (font, largeFont) = sizes
        fun label(text: String, color: String, font: BitmapFont) =
            Label(text, Label.LabelStyle(font, colorOf(color) ?: Color.CLEAR))
        fun button(fill: String, border: String) = VisTable().apply {
            background = fill(border)
            val face = VisTable()
            face.background = fill(fill)
            face.add(label(texts.first(), theme.hud.buttonText, font)).pad(PAD)
            add(face).pad(BORDER)
        }

        val panel = VisTable().apply { background = fill(theme.map.panel) }
        panel.add(label(texts.first(), theme.hud.titleText, largeFont)).left().pad(PAD).row()
        texts.drop(1).forEach { panel.add(label(it, theme.accents.secondaryText, font)).left().pad(PAD).row() }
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
        fonts?.run {
            first.dispose()
            second.dispose()
        }
        fonts = null
        fontKey = null
    }

    /** One line per language, so that the sample shows each script. */
    private fun sampleTexts(document: EditorDocument): List<String> = document.locales.languages.map { language ->
        val greeting = InterfaceTextsPage.text(document, language.tag, UiMessageKey.FACTORY_MAP_CONFIRM)
        "${language.displayName}: $greeting 0123456789"
    }

    /** The font in its normal and its large size. */
    private fun fontsFor(definition: UiTheme.Font, texts: List<String>): Pair<BitmapFont, BitmapFont>? {
        val file = fontFileIn(assetsRoot, definition.file)
        if (definition.size <= 0 || definition.largeSize <= 0 || file?.isRegularFile() != true) return null
        val characters = fontCharacters(texts, FreeTypeFontGenerator.DEFAULT_CHARS)
        val key = listOf(file, file.getLastModifiedTime(), definition.size, definition.largeSize, characters)
        if (key == fontKey) return fonts
        dispose()
        fontKey = key
        val font = generate(file, definition.size, characters) ?: return null
        val largeFont = generate(file, definition.largeSize, characters)
        if (largeFont == null) {
            font.dispose()
            return null
        }
        fonts = font to largeFont
        return fonts
    }

    private fun generate(file: Path, size: Int, characters: String): BitmapFont? = try {
        val generator = FreeTypeFontGenerator(Gdx.files.absolute(file.toString()))
        try {
            generator.generateFont(interfaceFontParameter(size, characters))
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
