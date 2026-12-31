package com.faultory.core.screens.menu

import com.badlogic.gdx.Input
import com.badlogic.gdx.InputAdapter
import com.faultory.core.controls.ControlAction
import com.faultory.core.controls.KeyBindings
import com.faultory.core.screens.worldview.PointerState

/**
 * The menu's share of input, ahead of the screen's own: an open menu takes every press. Releases
 * pass, so that a key held as the menu opened does not stay held under it.
 */
class MenuInput(
    private val menu: GameMenu,
    private val pointerState: PointerState,
    private val keys: KeyBindings,
    private val toggleFullscreen: () -> Unit
) : InputAdapter() {
    override fun keyDown(keycode: Int): Boolean {
        if (!menu.isAwaitingKey && keycode == keys.keyOf(ControlAction.FULLSCREEN)) {
            toggleFullscreen()
            return true
        }
        if (!menu.isOpen) return false
        menu.keyDown(keycode)
        return true
    }

    override fun mouseMoved(screenX: Int, screenY: Int): Boolean {
        if (!menu.isOpen) return false
        pointerState.update(screenX, screenY)
        menu.pointAt(pointerState.uiX, pointerState.uiY)
        return true
    }

    override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean = mouseMoved(screenX, screenY)

    override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
        if (!menu.isOpen) return false
        pointerState.update(screenX, screenY)
        if (button == Input.Buttons.LEFT) menu.click(pointerState.uiX, pointerState.uiY)
        return true
    }

    override fun scrolled(amountX: Float, amountY: Float): Boolean = menu.isOpen
}
