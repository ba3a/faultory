package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.scenes.scene2d.utils.UIUtils

/** macOS's other right-click. LWJGL reports it as a left click, so the game has to tell it apart. */
class ControlClick(
    private val isMac: Boolean = UIUtils.isMac,
    private val isControlDown: () -> Boolean = {
        Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT) || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT)
    }
) {
    fun isHeld(): Boolean = isMac && isControlDown()
}
