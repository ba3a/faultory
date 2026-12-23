package com.faultory.editor.ui.shop

import com.badlogic.gdx.utils.Disposable
import com.faultory.editor.model.EditorSession
import com.faultory.editor.ui.canvas.IdBox
import com.faultory.editor.ui.canvas.choiceBox
import com.kotcrab.vis.ui.widget.VisLabel
import com.kotcrab.vis.ui.widget.VisTable

/** The shop canvas below its tool bar. */
class ShopCanvasPanel(session: EditorSession) : VisTable(), Disposable {
    private val controller = ShopCanvasController(session)
    private val canvas = ShopCanvasActor(session, controller)
    private val tools = choiceBox(ShopTool.entries, ShopTool::label) { tool ->
        controller.tool = tool
        showOptions()
    }
    private val options = VisTable()
    private val status = VisLabel("")
    private val terrains = IdBox(controller::terrainChoices, { controller.terrain }) { controller.terrain = it }
    private val tiles = IdBox(controller::tileChoices, { controller.tileId }) { controller.tileId = it }
    private val walls = IdBox(controller::wallChoices, { controller.wallId }) { controller.wallId = it }

    init {
        val toolBar = VisTable()
        toolBar.add(tools).pad(2f)
        toolBar.add(options).pad(2f)
        add(toolBar).left().row()
        add(canvas).grow().row()
        add(status).left().pad(2f).growX()
        status.setEllipsis(true)
    }

    private fun showOptions() {
        options.clear()
        val picker = picker()
        if (picker != null) {
            picker.refresh()
            options.add(picker)
        } else if (controller.tool == ShopTool.AREAS) {
            options.add(choiceBox(ShopArea.entries, ShopArea::label, controller.area) { controller.area = it })
        }
    }

    /** The box of what the current tool places. */
    private fun picker(): IdBox? = when (controller.tool) {
        ShopTool.PAINT_TERRAIN -> terrains
        ShopTool.PIN_TILE -> tiles
        ShopTool.PIN_WALL -> walls
        ShopTool.SELECT, ShopTool.DRAW_BELT, ShopTool.AREAS -> null
    }

    override fun act(delta: Float) {
        super.act(delta)
        picker()?.refresh()
        status.setText(controller.message.orEmpty())
    }

    override fun dispose() {
        canvas.dispose()
    }
}
