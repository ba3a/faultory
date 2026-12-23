package com.faultory.editor.ui.tree

/** A form that must not be replaced without asking. */
interface SelectionHold {
    val isHolding: Boolean

    /** Asks the author; calls [proceed] when they give the form up, and [stay] when they keep it. */
    fun ask(proceed: () -> Unit, stay: () -> Unit)

    fun discard()
}

object SelectionBus {
    private val listeners = mutableListOf<(AssetSelection?) -> Unit>()

    /** The actions that wait for the open question, in the order they came. */
    private val waiting = mutableListOf<() -> Unit>()

    var current: AssetSelection? = null
        private set

    var hold: SelectionHold? = null

    val isHeld: Boolean get() = hold?.isHolding == true

    fun addListener(listener: (AssetSelection?) -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: (AssetSelection?) -> Unit) {
        listeners -= listener
    }

    /**
     * Runs [action], which replaces the open form, now or when its author gives it up. One click can
     * bring several actions; they share one question.
     */
    fun leave(action: () -> Unit) {
        val held = hold?.takeIf { it.isHolding }
        if (held == null) {
            action()
            return
        }
        waiting += action
        if (waiting.size == 1) held.ask(proceed = ::runWaiting, stay = waiting::clear)
    }

    private fun runWaiting() {
        val actions = waiting.toList()
        waiting.clear()
        actions.forEach { it() }
    }

    /** [then] runs after the selection is made, so never for one the author declined. */
    fun select(selection: AssetSelection?, then: () -> Unit = {}) = leave {
        current = selection
        listeners.toList().forEach { it(selection) }
        then()
    }

    /** Drops what the open form holds, for a change the author already confirmed. */
    fun discardHeld() {
        hold?.discard()
    }

    fun reset() {
        current = null
        hold = null
        waiting.clear()
        listeners.clear()
    }
}
