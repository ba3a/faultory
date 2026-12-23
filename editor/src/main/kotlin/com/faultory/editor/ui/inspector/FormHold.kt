package com.faultory.editor.ui.inspector

import com.badlogic.gdx.scenes.scene2d.Stage
import com.faultory.editor.ui.dialogs.ConfirmDialog
import com.faultory.editor.ui.tree.SelectionHold

/** Asks before the form of [state] is replaced while it holds an invalid value. */
class FormHold(
    private val state: FormState,
    private val stage: () -> Stage?,
    private val drop: () -> Unit,
) : SelectionHold {
    var onStay: () -> Unit = {}

    override val isHolding: Boolean get() = state.isInvalid

    override fun discard() = drop()

    override fun ask(proceed: () -> Unit, stay: () -> Unit) {
        val stage = stage()
        // Without a window there is nobody to ask, so the form stays.
        if (stage == null) {
            stay()
            return
        }
        ConfirmDialog(
            title = "Invalid value",
            message = "This form holds an invalid value that is not saved.",
            confirmText = "Discard",
            cancelText = "Stay",
            onConfirm = {
                discard()
                proceed()
            },
            onCancel = {
                stay()
                onStay()
            },
        ).showOn(stage)
    }
}
