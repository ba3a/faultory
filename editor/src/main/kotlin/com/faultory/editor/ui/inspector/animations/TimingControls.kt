package com.faultory.editor.ui.inspector.animations

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.faultory.core.graphics.ActionClip
import com.kotcrab.vis.ui.widget.VisCheckBox
import com.kotcrab.vis.ui.widget.VisLabel
import com.kotcrab.vis.ui.widget.VisTable
import com.kotcrab.vis.ui.widget.VisTextField

private const val NUMBER_FIELD_WIDTH = 55f
private const val REASON_WIDTH = 160f
private const val PAD = 2f

/** What an animation row's header does with each edit. */
internal class TimingEdits(
    val onLoop: (Boolean) -> Unit,
    val onDuration: (NumberInput) -> Unit,
    val onStride: (NumberInput) -> Unit,
)

/**
 * An animation row's header: the action's name, its Loop box, and its Frame duration and Stride
 * fields. Stride stays editable on a roto action, because syncSkin does not write it.
 */
internal fun timingControls(
    action: String,
    clip: ActionClip?,
    access: TimingAccess,
    edits: TimingEdits,
): VisTable {
    val editable = access == TimingAccess.Editable

    val loop = VisCheckBox("Loop").apply {
        isChecked = clip?.loop ?: true
        isDisabled = !editable
    }
    loop.addListener(object : ChangeListener() {
        override fun changed(event: ChangeEvent?, actor: Actor?) = edits.onLoop(loop.isChecked)
    })

    val duration = numberField(clip?.frameDurationSeconds, "default", editable, edits.onDuration)
    val stride = numberField(clip?.strideLength, "on time", clip != null, edits.onStride)

    return VisTable().apply {
        add(VisLabel(action)).colspan(2).left().pad(PAD).row()
        add(loop).colspan(2).left().pad(PAD).row()
        add(VisLabel("Frame (s)")).left().pad(PAD)
        add(duration).width(NUMBER_FIELD_WIDTH).left().pad(PAD).row()
        add(VisLabel("Stride (px)")).left().pad(PAD)
        add(stride).width(NUMBER_FIELD_WIDTH).left().pad(PAD).row()
        if (access is TimingAccess.ReadOnly) {
            val reason = VisLabel(access.reason).apply { setWrap(true) }
            add(reason).colspan(2).width(REASON_WIDTH).left().pad(PAD)
        }
    }
}

private fun numberField(
    value: Float?,
    emptyText: String,
    isEditable: Boolean,
    onInput: (NumberInput) -> Unit,
): VisTextField {
    val field = VisTextField(value?.toString().orEmpty()).apply {
        isDisabled = !isEditable
        messageText = emptyText
    }
    field.addListener(object : ChangeListener() {
        override fun changed(event: ChangeEvent?, actor: Actor?) {
            val input = parseNumberInput(field.text)
            field.color = if (input == NumberInput.Invalid) Color.RED else Color.WHITE
            onInput(input)
        }
    })
    return field
}
