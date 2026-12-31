package com.faultory.core.controls

import com.badlogic.gdx.Input
import com.faultory.core.i18n.UiMessageKey

/** What the player can put on another key. [id] is the preference file's name for it. */
enum class ControlAction(val id: String, val label: UiMessageKey, val defaultKey: Int) {
    PAN_UP("panUp", UiMessageKey.CONTROLS_PAN_UP, Input.Keys.W),
    PAN_LEFT("panLeft", UiMessageKey.CONTROLS_PAN_LEFT, Input.Keys.A),
    PAN_DOWN("panDown", UiMessageKey.CONTROLS_PAN_DOWN, Input.Keys.S),
    PAN_RIGHT("panRight", UiMessageKey.CONTROLS_PAN_RIGHT, Input.Keys.D),

    /** Pauses a shift. On the map, which has no pause, it opens or closes a level's card. */
    PAUSE("pause", UiMessageKey.CONTROLS_PAUSE, Input.Keys.SPACE),
    FULLSCREEN("fullscreen", UiMessageKey.CONTROLS_FULLSCREEN, Input.Keys.F11);

    companion object {
        val PAN = listOf(PAN_UP, PAN_LEFT, PAN_DOWN, PAN_RIGHT)
    }
}
