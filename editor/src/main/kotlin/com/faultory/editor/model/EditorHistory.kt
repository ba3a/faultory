package com.faultory.editor.model

import com.faultory.editor.ui.tree.AssetSelection

/**
 * The undo and redo steps of a session. Edits made under one key - typing in one field, or one
 * pointer gesture - merge into one step until [endEdit] or an edit under another key.
 */
class EditorHistory {
    /** One undoable change, with what was selected on each side of it. */
    data class Step(
        val before: EditorDocument,
        val after: EditorDocument,
        val selectionBefore: AssetSelection?,
        val selectionAfter: AssetSelection?,
    )

    private val done = mutableListOf<Step>()
    private val undone = mutableListOf<Step>()
    private var openKey: Any? = null
    private var fieldKey: Any? = null
    private var gestureKey: Any? = null

    val canUndo: Boolean get() = done.isNotEmpty()
    val canRedo: Boolean get() = undone.isNotEmpty()

    /** Edits made inside [block] belong to [field], and merge with the previous ones that did. */
    fun continuing(field: Any, block: () -> Unit) {
        fieldKey = field
        try {
            block()
        } finally {
            fieldKey = null
        }
    }

    /** Every edit from here to [endGesture] is one step, as for a drag. */
    fun beginGesture() {
        gestureKey = Any()
    }

    fun endGesture() {
        gestureKey = null
        endEdit()
    }

    /** Closes the open step: the next edit starts a new one. An open gesture stays one step. */
    fun endEdit() {
        if (gestureKey == null) openKey = null
    }

    fun record(step: Step) {
        val key = gestureKey ?: fieldKey
        undone.clear()
        val merged = if (key != null && key == openKey) {
            val open = done.removeAt(done.lastIndex)
            step.copy(before = open.before, selectionBefore = open.selectionBefore)
        } else {
            step
        }
        // Typing a value and then typing it back leaves nothing to undo.
        if (merged.before == merged.after) {
            openKey = null
        } else {
            done += merged
            openKey = key
        }
    }

    fun undo(): Step? = move(done, undone)

    fun redo(): Step? = move(undone, done)

    fun clear() {
        done.clear()
        undone.clear()
        openKey = null
    }

    private fun move(from: MutableList<Step>, to: MutableList<Step>): Step? {
        openKey = null
        if (from.isEmpty()) return null
        return from.removeAt(from.lastIndex).also { to += it }
    }
}
