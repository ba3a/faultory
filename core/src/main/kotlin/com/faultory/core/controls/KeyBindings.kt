package com.faultory.core.controls

import com.badlogic.gdx.Input
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.save.PlayerPreferencesRepository

/**
 * The player's key for each [ControlAction]; no two share one. A key code is a place on the keyboard,
 * named after what a US layout prints there, so [layoutLabel] gives what the player's own layout prints.
 */
class KeyBindings(
    private val preferences: PlayerPreferencesRepository,
    private val layoutLabel: (keycode: Int) -> String? = { null }
) {
    private var keys: Map<ControlAction, Int> = resolve(preferences.load().keys)

    fun keyOf(action: ControlAction): Int = keys.getValue(action)

    fun actionOf(keycode: Int): ControlAction? = keys.entries.firstOrNull { it.value == keycode }?.key

    /** Puts [action] on [keycode]; an action already there gets the old key. False for a key the game keeps. */
    fun bind(action: ControlAction, keycode: Int): Boolean {
        if (!isFree(keycode)) return false
        val previous = keyOf(action)
        val displaced = actionOf(keycode)
        store(keys + listOfNotNull(displaced?.let { it to previous }, action to keycode))
        return true
    }

    fun reset() = store(DEFAULTS)

    fun nameOf(action: ControlAction): String {
        val keycode = keyOf(action)
        if (keycode == Input.Keys.SPACE) return Messages.text(UiMessageKey.CONTROLS_KEY_SPACE)
        return layoutLabel(keycode) ?: Input.Keys.toString(keycode) ?: "#$keycode"
    }

    private fun store(next: Map<ControlAction, Int>) {
        keys = next
        val changed = next.filter { (action, key) -> key != action.defaultKey }.mapKeys { it.key.id }
        preferences.update { it.copy(keys = changed) }
    }

    companion object {
        private val DEFAULTS = ControlAction.entries.associateWith { it.defaultKey }

        /** Keys with one meaning everywhere, so that no binding can lock the player out of the menu. */
        private val FIXED = setOf(
            Input.Keys.UNKNOWN,
            Input.Keys.ESCAPE,
            Input.Keys.ENTER,
            Input.Keys.NUMPAD_ENTER,
            Input.Keys.UP,
            Input.Keys.DOWN,
            Input.Keys.LEFT,
            Input.Keys.RIGHT,
            // Held for a right click on macOS.
            Input.Keys.CONTROL_LEFT,
            Input.Keys.CONTROL_RIGHT,
            // The system's own key.
            Input.Keys.SYM,
            // Shape rendering, for development.
            Input.Keys.F9
        )

        private fun isFree(keycode: Int) = keycode in 1..Input.Keys.MAX_KEYCODE && keycode !in FIXED

        /** A stored key that is not usable gives its default; two actions on one key give all defaults. */
        private fun resolve(stored: Map<String, Int>): Map<ControlAction, Int> {
            val resolved = DEFAULTS.mapValues { (action, default) -> stored[action.id]?.takeIf(::isFree) ?: default }
            return resolved.takeIf { it.values.toSet().size == it.size } ?: DEFAULTS
        }
    }
}
