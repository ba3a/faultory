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

/** The terrain that [controller] paints with. Call [refresh] while it shows, to follow the catalog. */
class TerrainBox(private val controller: CanvasController) : VisSelectBox<String>() {
    init {
        addListener(changed { controller.terrain = selected })
    }

    fun refresh() {
        val ids = controller.terrainChoices()
        val chosen = controller.terrain
        if (items.toList() != ids) items = GdxArray(ids.toTypedArray())
        if (chosen != null && selected != chosen) selected = chosen
    }
}
