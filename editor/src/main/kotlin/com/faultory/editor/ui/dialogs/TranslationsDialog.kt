package com.faultory.editor.ui.dialogs

import com.badlogic.gdx.Input
import com.badlogic.gdx.scenes.scene2d.Stage
import com.faultory.core.i18n.MessageKey
import com.faultory.editor.model.EditorDocument
import com.kotcrab.vis.ui.widget.VisDialog
import com.kotcrab.vis.ui.widget.VisLabel
import com.kotcrab.vis.ui.widget.VisTextField
import java.util.Locale

class TranslationsDialog(
    title: String,
    private val messageKey: MessageKey,
    private val category: String,
    private val assetId: String,
    document: EditorDocument,
    private val onConfirm: (Map<Locale, String>) -> Unit,
) : VisDialog(title) {

    private data class Row(val locale: Locale, val field: VisTextField)

    private val rows: List<Row>

    init {
        isModal = true
        contentTable.pad(16f).defaults().pad(6f)
        contentTable.add(VisLabel("Field: ${messageKey.path}")).colspan(2).left().row()
        contentTable.add(VisLabel("Asset: $category / $assetId")).colspan(2).left().row()
        contentTable.add(VisLabel("Locale")).left()
        contentTable.add(VisLabel("Value")).left().row()

        rows = document.locales.locales().map { locale ->
            val current = document.translations.value(messageKey, category, assetId, locale)
            val field = VisTextField(current).apply { messageText = "" }
            contentTable.add(VisLabel(locale.toLanguageTag())).left().pad(4f)
            contentTable.add(field).growX().minWidth(280f).pad(4f).row()
            Row(locale, field)
        }

        button("OK", CONFIRM)
        button("Cancel", CANCEL)
        key(Input.Keys.ENTER, CONFIRM)
        key(Input.Keys.ESCAPE, CANCEL)
    }

    override fun result(obj: Any?) {
        if (obj == CONFIRM) onConfirm(rows.associate { it.locale to it.field.text })
    }

    fun showOn(stage: Stage): TranslationsDialog {
        show(stage)
        return this
    }

    companion object {
        private val CONFIRM = Any()
        private val CANCEL = Any()
    }
}
