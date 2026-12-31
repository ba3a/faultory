package com.faultory.core.screens.menu

import com.badlogic.gdx.Input
import com.faultory.core.audio.InterfaceSound
import com.faultory.core.controls.ControlAction
import com.faultory.core.controls.KeyBindings
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility

/**
 * One row of a page. Texts are read on every draw, so a change of language or value shows at once.
 * A row that [steps] is a setting: [run] gets the direction to step it. Any other row gets 1.
 */
class MenuItem(
    val label: () -> String,
    val value: (() -> String)? = null,
    val steps: Boolean = value != null,
    val run: (step: Int) -> Unit
)

/** A paragraph, or with a [detail] a key and what it does. */
data class MenuLine(val text: String, val detail: String? = null)

class MenuPage(
    val title: () -> String,
    val lines: () -> List<MenuLine> = { emptyList() },
    val items: List<MenuItem>
)

/**
 * The player's menu over a screen: a stack of pages, driven by pointer and keyboard. The pointer and
 * the keys share one selection. The screen under an open menu gets no input and must stand still.
 */
class GameMenu(
    private val visibility: ChromeVisibility,
    private val textHeight: (text: String, width: Float) -> Float,
    private val keys: KeyBindings,
    private val onOpened: () -> Unit = {},
    private val onClosed: () -> Unit = {},
    private val onSound: (InterfaceSound) -> Unit = {}
) {
    private class Entry(val page: MenuPage, var selectedIndex: Int = 0)

    private val stack = ArrayDeque<Entry>()
    private var keyListener: ((keycode: Int) -> Boolean)? = null

    /** Null while menus are hidden, so nothing waits on an unseen one. */
    val page: MenuPage?
        get() = stack.lastOrNull()?.page?.takeIf { visibility.isVisible(ChromeElement.GAME_MENU) }

    val isOpen: Boolean get() = page != null

    val isAwaitingKey: Boolean get() = isOpen && keyListener != null

    val selectedIndex: Int get() = stack.lastOrNull()?.selectedIndex ?: 0

    fun layout(): MenuLayout? = page?.let { MenuLayout.of(it, textHeight) }

    /** Opens the menu at [root]; false when menus are hidden. */
    fun open(root: MenuPage): Boolean {
        if (!visibility.isVisible(ChromeElement.GAME_MENU)) return false
        keyListener = null
        stack.clear()
        stack.addLast(Entry(root))
        onOpened()
        return true
    }

    fun push(next: MenuPage) {
        stack.addLast(Entry(next))
    }

    /** Gives [listener] every key but Esc, until it accepts one. Esc or a click ends the wait. */
    fun awaitKey(listener: (keycode: Int) -> Boolean) {
        keyListener = listener
    }

    /** To the page before, or out of the menu from the first one. */
    fun back() {
        if (stack.size <= 1) close() else stack.removeLast()
    }

    fun close() {
        keyListener = null
        if (stack.isEmpty()) return
        stack.clear()
        onClosed()
    }

    fun keyDown(keycode: Int) {
        val items = page?.items ?: return
        keyListener?.let { listener ->
            if (keycode == Input.Keys.ESCAPE || listener(keycode)) keyListener = null
            return
        }
        when (keycode) {
            Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER, Input.Keys.SPACE -> press(selectedIndex)
            Input.Keys.ESCAPE -> back()
            Input.Keys.UP, keys.keyOf(ControlAction.PAN_UP) -> select(selectedIndex - 1, items.size)
            Input.Keys.DOWN, keys.keyOf(ControlAction.PAN_DOWN) -> select(selectedIndex + 1, items.size)
            Input.Keys.LEFT, keys.keyOf(ControlAction.PAN_LEFT) -> step(-1)
            Input.Keys.RIGHT, keys.keyOf(ControlAction.PAN_RIGHT) -> step(1)
        }
    }

    fun pointAt(uiX: Float, uiY: Float) {
        itemAt(uiX, uiY)?.let(::moveSelection)
    }

    fun click(uiX: Float, uiY: Float) {
        keyListener = null
        val index = itemAt(uiX, uiY) ?: return
        stack.last().selectedIndex = index
        press(index)
    }

    private fun press(index: Int) {
        val item = page?.items?.getOrNull(index) ?: return
        item.run(1)
        onSound(InterfaceSound.PRESS)
    }

    private fun itemAt(uiX: Float, uiY: Float): Int? =
        layout()?.items?.indexOfFirst { it.contains(uiX, uiY) }?.takeIf { it >= 0 }

    private fun select(index: Int, count: Int) {
        if (count > 0) moveSelection(index.mod(count))
    }

    private fun moveSelection(index: Int) {
        if (index == selectedIndex) return
        stack.last().selectedIndex = index
        onSound(InterfaceSound.SELECT)
    }

    private fun step(direction: Int) {
        val item = page?.items?.getOrNull(selectedIndex)?.takeIf { it.steps } ?: return
        item.run(direction)
        onSound(InterfaceSound.PRESS)
    }
}
