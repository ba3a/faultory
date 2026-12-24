package com.faultory.editor.ui.inspector

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.utils.Disposable
import com.faultory.editor.model.EditorSession
import com.faultory.editor.theme.FontImportService
import com.faultory.editor.theme.NinePatchPreview
import com.faultory.editor.theme.ThemeSamplePanel
import com.faultory.editor.ui.dialogs.ConfirmDialog
import com.kotcrab.vis.ui.widget.VisTable
import com.kotcrab.vis.ui.widget.VisTextButton
import com.kotcrab.vis.ui.widget.file.FileChooser
import com.kotcrab.vis.ui.widget.file.FileChooserAdapter
import com.kotcrab.vis.ui.widget.file.FileTypeFilter
import java.io.IOException
import java.nio.file.Path
import com.badlogic.gdx.utils.Array as GdxArray

/** Under the theme's form: the font import, a sample of the theme and its nine-patch art. */
class ThemePanel(
    private val session: EditorSession,
    private val onImported: () -> Unit,
) : Disposable {
    private val sample = ThemeSamplePanel(session.repository.rootPath)
    private val ninePatches = NinePatchPreview(session.repository.rootPath)
    private val fonts = FontImportService(session.repository.rootPath)

    val actor = VisTable()

    init {
        val importButton = VisTextButton("Import font…")
        importButton.addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) = chooseFont()
        })
        actor.left()
        actor.add(importButton).left().pad(PAD).row()
        actor.add(sample.actor).left().row()
        actor.add(ninePatches.actor).left().row()
    }

    fun refresh() {
        sample.show(session.document)
        ninePatches.show(session.document.uiTheme.art)
    }

    override fun dispose() {
        sample.dispose()
        ninePatches.dispose()
    }

    private fun chooseFont() {
        val stage = actor.stage ?: return
        val chooser = FileChooser(FileChooser.Mode.OPEN).apply {
            selectionMode = FileChooser.SelectionMode.FILES
            setFileTypeFilter(
                FileTypeFilter(false).apply {
                    addRule("Fonts (*.ttf, *.otf)", "ttf", "otf")
                }
            )
            setListener(object : FileChooserAdapter() {
                override fun selected(files: GdxArray<FileHandle>) {
                    confirmImport(files.firstOrNull()?.file()?.toPath() ?: return)
                }
            })
        }
        stage.addActor(chooser.fadeIn())
    }

    private fun confirmImport(source: Path) {
        val stage = actor.stage ?: return
        if (!fonts.replaces(source)) {
            import(source)
            return
        }
        ConfirmDialog(
            title = "Replace font",
            message = "assets/fonts already has ${source.fileName}. Replace it? Undo does not restore it.",
            confirmText = "Replace",
            onConfirm = { import(source) },
        ).showOn(stage)
    }

    private fun import(source: Path) {
        val path = try {
            fonts.copy(source)
        } catch (failure: IOException) {
            report(failure)
            return
        } catch (failure: IllegalArgumentException) {
            report(failure)
            return
        }
        session.history.endEdit()
        session.edit { it.copy(uiTheme = it.uiTheme.copy(font = it.uiTheme.font.copy(file = path))) }
        onImported()
    }

    private fun report(failure: Exception) {
        val stage = actor.stage ?: return
        ConfirmDialog.info(stage, "Import failed", failure.message ?: failure.toString())
    }

    private companion object {
        const val PAD = 6f
    }
}
