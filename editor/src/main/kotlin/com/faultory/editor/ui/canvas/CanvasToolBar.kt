package com.faultory.editor.ui.canvas

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.kotcrab.vis.ui.widget.VisSelectBox
import com.badlogic.gdx.utils.Array as GdxArray

/** A listener that runs [action] on every change of a widget. */
fun changed(action: () -> Unit) = object : ChangeListener() {
    override fun changed(event: ChangeEvent?, actor: Actor?) = action()
}

/** A select box of [values] by their [label], for a canvas tool bar. */
fun <T> choiceBox(
    values: List<T>,
    label: (T) -> String,
    initial: T = values.first(),
    onChoice: (T) -> Unit,
): VisSelectBox<String> {
    val box = VisSelectBox<String>()
    box.items = GdxArray(values.map(label).toTypedArray())
    box.selected = label(initial)
    box.addListener(changed { onChoice(values[box.selectedIndex]) })
    return box
}

/**
 * The catalog entry that a tool places. [choices] gives the catalog's ids and moves [chosen] to one
 * of them. Call [refresh] while the box shows, to follow the catalog.
 */
class IdBox(
    private val choices: () -> List<String>,
    private val chosen: () -> String?,
    onChoice: (String) -> Unit,
) : VisSelectBox<String>() {
    init {
        addListener(changed { onChoice(selected) })
    }

    fun refresh() {
        val ids = choices()
        val chosen = chosen()
        if (items.toList() != ids) items = GdxArray(ids.toTypedArray())
        if (chosen != null && selected != chosen) selected = chosen
    }
}
