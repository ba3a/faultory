package com.faultory.editor.ui.map

import com.badlogic.gdx.utils.Disposable
import com.faultory.editor.model.EditorSession
import com.faultory.editor.ui.canvas.IdBox
import com.faultory.editor.ui.canvas.changed
import com.faultory.editor.ui.canvas.choiceBox
import com.kotcrab.vis.ui.widget.VisCheckBox
import com.kotcrab.vis.ui.widget.VisLabel
import com.kotcrab.vis.ui.widget.VisTable

/** The map canvas below its tool bar. */
class MapCanvasPanel(private val session: EditorSession) : VisTable(), Disposable {
    private val controller = MapCanvasController(session)
    private val preview = MapPreviewRun(session)
    private val canvas = MapCanvasActor(session, controller, preview)
    private val previewPanel = MapPreviewPanel(session, preview)
    private val body = VisTable()
    private val tools = choiceBox(MapTool.entries, MapTool::label) { tool ->
        controller.tool = tool
        showOptions()
    }
    private val options = VisTable()
    private val status = VisLabel("")
    private val terrains = IdBox(controller::terrainChoices, { controller.terrain }) { controller.terrain = it }

    init {
        val toolBar = VisTable()
        toolBar.add(tools).pad(2f)
        toolBar.add(options).pad(2f)
        val previewToggle = VisCheckBox("Preview")
        previewToggle.addListener(changed { setPreview(previewToggle.isChecked) })
        toolBar.add(previewToggle).pad(2f)
        add(toolBar).left().row()
        add(body).grow().row()
        body.add(canvas).grow()
        add(status).left().pad(2f).growX()
        status.setEllipsis(true)
    }

    /** The tools are inactive while the preview runs; its panel takes a place beside the canvas. */
    private fun setPreview(isOn: Boolean) {
        preview.isOn = isOn
        tools.isDisabled = isOn
        options.isVisible = !isOn
        body.clear()
        body.add(canvas).grow()
        if (isOn) body.add(previewPanel).growY()
    }

    private fun showOptions() {
        options.clear()
        when (controller.tool) {
            MapTool.PAINT_TERRAIN -> {
                terrains.refresh()
                options.add(terrains)
            }
            MapTool.AREAS -> options.add(
                choiceBox(MapArea.entries, MapArea::label, controller.area) { controller.area = it }
            )
            else -> Unit
        }
    }

    override fun act(delta: Float) {
        super.act(delta)
        if (controller.tool == MapTool.PAINT_TERRAIN) terrains.refresh()
        status.setText((if (preview.isOn) preview.message else controller.message).orEmpty())
    }

    override fun dispose() {
        canvas.dispose()
    }
}
