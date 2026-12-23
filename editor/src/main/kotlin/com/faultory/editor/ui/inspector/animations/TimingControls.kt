package com.faultory.editor.ui.inspector.animations

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.faultory.core.graphics.ActionClip
import com.kotcrab.vis.ui.widget.VisCheckBox
import com.kotcrab.vis.ui.widget.VisLabel
import com.kotcrab.vis.ui.widget.VisTable
import com.kotcrab.vis.ui.widget.VisTextField

private const val DURATION_FIELD_WIDTH = 55f
private const val REASON_WIDTH = 160f
private const val PAD = 2f

/** An animation row's header: the action's name, its Loop box and its Frame duration field. */
internal fun timingControls(
    action: String,
    clip: ActionClip?,
    access: TimingAccess,
    onLoop: (Boolean) -> Unit,
    onDuration: (DurationInput) -> Unit,
): VisTable {
    val editable = access == TimingAccess.Editable

    val loop = VisCheckBox("Loop").apply {
        isChecked = clip?.loop ?: true
        isDisabled = !editable
    }
    loop.addListener(object : ChangeListener() {
        override fun changed(event: ChangeEvent?, actor: Actor?) = onLoop(loop.isChecked)
    })

    val duration = VisTextField(clip?.frameDurationSeconds?.toString().orEmpty()).apply {
        isDisabled = !editable
        messageText = "default"
    }
    duration.addListener(object : ChangeListener() {
        override fun changed(event: ChangeEvent?, actor: Actor?) {
            val input = parseFrameDuration(duration.text)
            duration.color = if (input == DurationInput.Invalid) Color.RED else Color.WHITE
            onDuration(input)
        }
    })

    return VisTable().apply {
        add(VisLabel(action)).colspan(2).left().pad(PAD).row()
        add(loop).colspan(2).left().pad(PAD).row()
        add(VisLabel("Frame (s)")).left().pad(PAD)
        add(duration).width(DURATION_FIELD_WIDTH).left().pad(PAD).row()
        if (access is TimingAccess.ReadOnly) {
            val reason = VisLabel(access.reason).apply { setWrap(true) }
            add(reason).colspan(2).width(REASON_WIDTH).left().pad(PAD)
        }
    }
}
