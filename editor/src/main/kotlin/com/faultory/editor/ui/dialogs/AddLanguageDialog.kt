package com.faultory.editor.ui.dialogs

import com.badlogic.gdx.Input
import com.badlogic.gdx.scenes.scene2d.Stage
import com.kotcrab.vis.ui.widget.VisDialog
import com.kotcrab.vis.ui.widget.VisLabel
import com.kotcrab.vis.ui.widget.VisTextField

class AddLanguageDialog(
    private val onConfirm: (tag: String, displayName: String) -> Unit,
) : VisDialog("Add language") {

    private val tag = VisTextField()
    private val displayName = VisTextField()

    init {
        isModal = true
        contentTable.pad(PADDING).defaults().pad(SPACING)
        contentTable.add(VisLabel("Language tag (names the files)")).left()
        contentTable.add(tag).growX().minWidth(FIELD_WIDTH).row()
        contentTable.add(VisLabel("Display name")).left()
        contentTable.add(displayName).growX().minWidth(FIELD_WIDTH).row()

        button("OK", CONFIRM)
        button("Cancel", CANCEL)
        key(Input.Keys.ENTER, CONFIRM)
        key(Input.Keys.ESCAPE, CANCEL)
    }

    override fun result(obj: Any?) {
        if (obj == CONFIRM) onConfirm(tag.text.trim(), displayName.text.trim())
    }

    fun showOn(stage: Stage): AddLanguageDialog {
        show(stage)
        stage.keyboardFocus = tag
        return this
    }

    private companion object {
        val CONFIRM = Any()
        val CANCEL = Any()
        const val PADDING = 16f
        const val SPACING = 6f
        const val FIELD_WIDTH = 240f
    }
}
