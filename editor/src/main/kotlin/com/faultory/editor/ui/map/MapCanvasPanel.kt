package com.faultory.editor.ui.map

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.utils.Disposable
import com.faultory.editor.model.EditorSession
import com.kotcrab.vis.ui.widget.VisLabel
import com.kotcrab.vis.ui.widget.VisSelectBox
import com.kotcrab.vis.ui.widget.VisTable
import com.badlogic.gdx.utils.Array as GdxArray

/** The map canvas below its tool bar. */
class MapCanvasPanel(private val session: EditorSession) : VisTable(), Disposable {
    private val controller = MapCanvasController(session)
    private val canvas = MapCanvasActor(session, controller)
    private val options = VisTable()
    private val status = VisLabel("")
    private val terrains = VisSelectBox<String>()

    init {
        val toolBar = VisTable()
        toolBar.add(choice(MapTool.entries, MapTool::label) { tool ->
            controller.tool = tool
            showOptions()
        }).pad(2f)
        toolBar.add(options).pad(2f)
        terrains.addListener(changed { controller.terrain = terrains.selected })
        add(toolBar).left().row()
        add(canvas).grow().row()
        add(status).left().pad(2f).growX()
        status.setEllipsis(true)
    }

    private fun showOptions() {
        options.clear()
        when (controller.tool) {
            MapTool.PAINT_TERRAIN -> {
                showTerrains()
                options.add(terrains)
            }
            MapTool.AREAS -> options.add(
                choice(MapArea.entries, MapArea::label, controller.area) { controller.area = it }
            )
            else -> Unit
        }
    }

    private fun showTerrains() {
        val ids = controller.terrainChoices()
        val chosen = controller.terrain
        if (terrains.items.toList() != ids) terrains.items = GdxArray(ids.toTypedArray())
        if (chosen != null && terrains.selected != chosen) terrains.selected = chosen
    }

    private fun <T> choice(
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

    private fun changed(action: () -> Unit) = object : ChangeListener() {
        override fun changed(event: ChangeEvent?, actor: Actor?) = action()
    }

    override fun act(delta: Float) {
        super.act(delta)
        if (controller.tool == MapTool.PAINT_TERRAIN) showTerrains()
        status.setText(controller.message.orEmpty())
    }

    override fun dispose() {
        canvas.dispose()
    }
}
