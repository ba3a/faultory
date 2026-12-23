package com.faultory.editor.ui.canvas

import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.ui.Widget
import com.badlogic.gdx.utils.Disposable
import com.faultory.core.scenery.SceneryContent
import com.faultory.core.scenery.SceneryLayout
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.core.shop.tilesThrough
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.EditorSession
import com.faultory.editor.ui.HoverScrollFocus
import kotlin.math.abs
import kotlin.math.pow

/** The ground of a canvas: its scenery laid out, and the cells that it covers. */
class CanvasGround(val layout: SceneryLayout, val cells: TileRect)

/**
 * A canvas over the session's document: scenery and walls, and on them what a subclass draws. The
 * pointer goes to [controller]; a right or middle drag, or a drag the tool declines, pans, and the
 * wheel zooms.
 */
abstract class CanvasActor(
    private val session: EditorSession,
    private val controller: CanvasController,
) : Widget(), Disposable {
    private val painter = SceneryPainter(session.repository.rootPath)
    protected val view = CanvasView()
    private var shown: Scene? = null
    private var shownSubject: Any? = null

    private class Scene(val document: EditorDocument, val content: SceneryContent, val ground: CanvasGround)

    /** While true, the pointer only pans and zooms. */
    protected open val isViewOnly: Boolean get() = false

    init {
        addListener(PointerListener())
    }

    /** Which part of the document the canvas shows; another one is fitted into view afresh. */
    protected open val subject: Any? get() = null

    /** Lays out the scenery of [document], once per document; null when there is nothing to show. */
    protected abstract fun layOut(document: EditorDocument, content: SceneryContent): CanvasGround?

    /** Draws what stands on the ground. */
    protected abstract fun drawContent(batch: Batch, document: EditorDocument)

    private fun scene(): Scene? {
        val document = session.document
        val current = subject
        if (current != shownSubject) {
            shownSubject = current
            shown = null
            view.forget()
        }
        shown?.takeIf { it.document === document }?.let { return it }
        val content = document.sceneryContent()
        shown = layOut(document, content)?.let { Scene(document, content, it) }
        painter.forgetArt()
        return shown
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        validate()
        val scene = scene() ?: return
        if (view.pixelsPerTile <= 0f) view.fit(scene.ground.cells, width, height)
        if (view.pixelsPerTile <= 0f) return
        batch.flush()
        if (!clipBegin()) return
        val previous = batch.packedColor
        painter.frame(batch, view, x, y)
        painter.scenery(scene.ground.layout, scene.content, scene.ground.cells)
        drawContent(batch, scene.document)
        batch.packedColor = previous
        batch.flush()
        clipEnd()
    }

    /** The tile that the pointer at ([x], [y]) stands for. */
    private fun tileUnder(x: Float, y: Float) = view.tileAt(x, y, controller.pointerOffset)

    protected fun fill(tileX: Float, tileY: Float, width: Float, height: Float, color: Color) {
        painter.fill(tileX, tileY, width, height, color)
    }

    /** [tile], less [inset] on each side. */
    protected fun mark(tile: TileCoordinate, inset: Float, color: Color) {
        fill(tile.x + inset, tile.y + inset, 1f - 2 * inset, 1f - 2 * inset, color)
    }

    protected fun drawPath(path: List<TileCoordinate>, inset: Float, color: Color) {
        tilesThrough(path).forEach { mark(it, inset, color) }
    }

    /** The points of a path; [held] is the point that Delete removes from a selected one. */
    protected fun drawPoints(points: List<TileCoordinate>, selected: Boolean, held: Int?) {
        points.forEachIndexed { index, point ->
            val color = if (selected && held == index) HELD else if (selected) SELECTED else POINT
            mark(point, POINT_INSET, color)
        }
    }

    /** The outline of an edited area; a held one shows as selected. */
    protected fun drawFrame(area: TileRect, color: Color, isHeld: Boolean) {
        painter.outline(area, if (isHeld) SELECTED else color, if (isHeld) HELD_LINE else LINE)
    }

    override fun dispose() {
        painter.dispose()
    }

    private inner class PointerListener : InputListener() {
        private var button = NO_BUTTON
        private var isPanning = false
        private var lastX = 0f
        private var lastY = 0f
        private var travelled = 0f

        override fun touchDown(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int): Boolean {
            if (this.button != NO_BUTTON || view.pixelsPerTile <= 0f) return false
            this.button = button
            lastX = x
            lastY = y
            travelled = 0f
            stage?.keyboardFocus = this@CanvasActor
            isPanning = button != Input.Buttons.LEFT || isViewOnly || !controller.press(tileUnder(x, y))
            return true
        }

        override fun touchDragged(event: InputEvent, x: Float, y: Float, pointer: Int) {
            travelled += abs(x - lastX) + abs(y - lastY)
            if (isPanning) view.panBy(x - lastX, y - lastY) else controller.drag(tileUnder(x, y))
            lastX = x
            lastY = y
        }

        override fun touchUp(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int) {
            if (this.button == NO_BUTTON) return
            if (this.button == Input.Buttons.LEFT) {
                controller.release()
            } else if (this.button == Input.Buttons.RIGHT && travelled < CLICK_SLOP && !isViewOnly) {
                controller.secondaryClick(tileUnder(x, y))
            }
            this.button = NO_BUTTON
        }

        override fun scrolled(event: InputEvent, x: Float, y: Float, amountX: Float, amountY: Float): Boolean {
            view.zoomAt(x, y, ZOOM_STEP.pow(-amountY))
            return true
        }

        override fun enter(event: InputEvent, x: Float, y: Float, pointer: Int, fromActor: Actor?) {
            if (pointer == HoverScrollFocus.MOUSE) stage?.scrollFocus = this@CanvasActor
        }

        override fun exit(event: InputEvent, x: Float, y: Float, pointer: Int, toActor: Actor?) {
            if (pointer != HoverScrollFocus.MOUSE) return
            val stage = stage ?: return
            stage.scrollFocus = HoverScrollFocus.releaseOnExit(stage.scrollFocus, this@CanvasActor)
        }

        override fun keyDown(event: InputEvent, keycode: Int): Boolean {
            if (isViewOnly || keycode != Input.Keys.FORWARD_DEL && keycode != Input.Keys.BACKSPACE) return false
            controller.delete()
            return true
        }
    }

    protected companion object {
        val SELECTED = Color(1f, 0.85f, 0.2f, 1f)
        private val HELD = Color(1f, 0.45f, 0.1f, 1f)
        private val POINT = Color(0.8f, 0.85f, 0.9f, 1f)
        private const val NO_BUTTON = -1
        private const val CLICK_SLOP = 4f
        private const val ZOOM_STEP = 1.15f
        private const val LINE = 1f
        private const val HELD_LINE = 3f
        private const val POINT_INSET = 0.22f
    }
}
