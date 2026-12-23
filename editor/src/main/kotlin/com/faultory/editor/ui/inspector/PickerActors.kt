package com.faultory.editor.ui.inspector

import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.kotcrab.vis.ui.widget.VisTable
import com.kotcrab.vis.ui.widget.VisTextButton
import com.kotcrab.vis.ui.widget.VisTextField

/** The widgets of the reference fields. [refresh] makes them follow the values of the other fields. */
class PickerActors(
    private val choices: () -> ReferenceChoices,
    private val values: (PropertyEditor) -> FormValues?,
    private val typingField: (String, () -> Unit, (String) -> Boolean) -> VisTextField,
) {
    private val refreshers = mutableListOf<() -> Unit>()

    fun refresh() = refreshers.toList().forEach { it() }

    fun forget() = refreshers.clear()

    private fun choicesFor(editor: PropertyEditor, type: CatalogType, value: String, withNone: Boolean) =
        values(editor)?.let { choices().choices(type, value, it, withNone) }.orEmpty()

    private fun choiceBox(
        choices: () -> List<Choice>,
        current: () -> String,
        pick: (String) -> Unit,
    ): ChoiceBox = ChoiceBox(choices, current, pick).also { refreshers += it::refresh }

    fun single(
        editor: IdReferenceEditor,
        onChange: () -> Unit,
    ): com.badlogic.gdx.scenes.scene2d.Actor {
        val select = choiceBox(
            choices = { choicesFor(editor, editor.catalogType, editor.value, editor.isNullable) },
            current = { editor.value },
        ) {
            editor.value = it
            onChange()
        }
        if (editor.catalogType !in TYPEABLE) return select
        // A counter key can be new, and a suffix can be typed where the counter has no closed list.
        val field = typingField(editor.value, onChange) { text ->
            (text != editor.value).also { if (it) editor.value = text }
        }
        fun follow() {
            val values = values(editor) ?: return
            field.isDisabled = !choices().acceptsText(editor.catalogType, values)
            if (field.text != editor.value) field.text = editor.value
        }
        follow()
        refreshers += ::follow
        return VisTable().apply {
            add(select).growX().pad(2f)
            add(field).growX().pad(2f)
        }
    }

    fun list(
        table: VisTable,
        editor: IdReferenceListEditor,
        onChange: () -> Unit,
    ) {
        fun rebuild() {
            fun button(text: String, enabled: Boolean, change: () -> Unit) = VisTextButton(text).apply {
                isDisabled = !enabled
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                        change()
                        onChange()
                        rebuild()
                    }
                })
            }
            table.clear()
            table.top().left()
            editor.values.forEachIndexed { index, _ ->
                val select = choiceBox(
                    choices = {
                        val value = editor.values.getOrNull(index).orEmpty()
                        choicesFor(editor, editor.catalogType, value, withNone = false)
                    },
                    current = { editor.values.getOrNull(index).orEmpty() },
                ) {
                    editor.values[index] = it
                    onChange()
                }
                table.add(select).growX().pad(2f)
                table.add(button("\u2191", index > 0) { editor.move(index, index - 1) }).pad(2f)
                table.add(button("\u2193", index < editor.values.lastIndex) { editor.move(index, index + 1) })
                    .pad(2f)
                table.add(button("-", true) { editor.removeAt(index) }).pad(2f).row()
            }
            val ids = values(editor)?.let { choices().ids(editor.catalogType, it) }.orEmpty()
            val add = button("+ add", ids.isNotEmpty()) {
                editor.add(ids.firstOrNull { it !in editor.values } ?: ids.first())
            }
            table.add(add).colspan(LIST_COLUMNS).left().pad(2f).row()
        }
        rebuild()
    }

    private companion object {
        /** The select box, the two move buttons and the remove button. */
        const val LIST_COLUMNS = 4

        val TYPEABLE = setOf(CatalogType.COUNTER_KEY, CatalogType.COUNTER_SUFFIX)
    }
}
