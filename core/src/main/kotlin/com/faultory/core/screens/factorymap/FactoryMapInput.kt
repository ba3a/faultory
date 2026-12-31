package com.faultory.core.screens.factorymap

import com.badlogic.gdx.Input
import com.badlogic.gdx.InputAdapter
import com.faultory.core.screens.worldview.PointerState

/**
 * The map's share of input, ahead of the camera's: whatever it declines - a press on empty ground,
 * a pan key, the wheel - moves the camera.
 */
class FactoryMapInput(
    private val controller: FactoryMapController,
    private val layout: MapLayout,
    private val hud: MapHud,
    private val pointerState: PointerState,
    /** The actor with a text at a world point; actors are small, so they are hit first. */
    private val actorAt: (Float, Float) -> MapTarget.Actor? = { _, _ -> null },
    private val isPropShown: (String) -> Boolean = { true },
    /** While it plays, a key or click only skips it. */
    private val returnScene: ReturnScene,
    private val openMenu: () -> Unit
) : InputAdapter() {
    /** True while a click is being handled, so a card it opens is anchored at the pointer. */
    var isClicking = false
        private set

    override fun keyDown(keycode: Int): Boolean {
        if (returnScene.skip() || controller.keyDown(keycode)) return true
        if (keycode != Input.Keys.ESCAPE) return false
        openMenu()
        return true
    }

    /** The wheel would pull the camera off the return scene's course. */
    override fun scrolled(amountX: Float, amountY: Float): Boolean = returnScene.isPlaying

    override fun mouseMoved(screenX: Int, screenY: Int): Boolean {
        pointerState.update(screenX, screenY)
        refreshHover()
        return false
    }

    /** What the pointer rests on; also called after the camera moves under a still pointer. */
    fun refreshHover() {
        if (!pointerState.hasPosition) return
        controller.hover(if (isOverInterface()) null else worldTarget())
    }

    override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
        if (returnScene.skip()) return true
        if (button != Input.Buttons.LEFT) return false
        pointerState.update(screenX, screenY)
        val uiX = pointerState.uiX
        val uiY = pointerState.uiY
        if (controller.confirmation != null) {
            if (MapHud.confirmBounds.contains(uiX, uiY)) controller.accept()
            if (MapHud.cancelBounds.contains(uiX, uiY)) controller.cancel()
            return true
        }
        // The card draws over the menu button, so it is hit first.
        val card = hud.placedCard()
        if (card != null && card.bounds.contains(uiX, uiY)) {
            press(card)
            return true
        }
        if (hud.isMenuButtonAt(uiX, uiY)) {
            openMenu()
            return true
        }
        val target = worldTarget()
        isClicking = true
        controller.click(target)
        isClicking = false
        return target != null
    }

    private fun press(card: PlacedCard) {
        val pressed = card.buttonAt(pointerState.uiX, pointerState.uiY)?.takeIf { it.isEnabled } ?: return
        val levelId = (controller.openCard as? OpenCard.Level)?.levelId ?: return
        when (pressed.action) {
            CardAction.PLAY -> controller.play(levelId)
            CardAction.RESTART -> controller.restart(levelId)
        }
    }

    private fun isOverInterface(): Boolean =
        controller.confirmation != null ||
            hud.isMenuButtonAt(pointerState.uiX, pointerState.uiY) ||
            hud.placedCard()?.bounds?.contains(pointerState.uiX, pointerState.uiY) == true

    private fun worldTarget(): MapTarget? = actorAt(pointerState.worldX, pointerState.worldY)
        ?: layout.hitTest(pointerState.worldX, pointerState.worldY, isPropShown)
}
