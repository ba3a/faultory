package com.faultory.editor.ui.inspector

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.utils.Array as GdxArray
import com.kotcrab.vis.ui.widget.VisSelectBox

/** A select box of [choices]; [refresh] reads them again, as they can depend on other fields. */
class ChoiceBox(
    private val choices: () -> List<Choice>,
    private val current: () -> String,
    private val pick: (String) -> Unit,
) : VisSelectBox<String>() {
    private var shown: List<Choice> = emptyList()

    init {
        // New entries must not count as a pick.
        selection.setProgrammaticChangeEvents(false)
        refresh()
        addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) {
                val choice = shown.getOrNull(selectedIndex) ?: return
                if (choice.value != current()) pick(choice.value)
            }
        })
    }

    fun refresh() {
        // No entries at all means the form no longer shows the field.
        shown = choices().ifEmpty { return }
        items = GdxArray(shown.map { it.label }.toTypedArray())
        selectedIndex = shown.indexOfFirst { it.value == current() }.coerceAtLeast(0)
    }
}
