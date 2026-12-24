package com.faultory.editor.ui.inspector

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.utils.Disposable
import com.faultory.editor.theme.colorOf
import com.faultory.editor.theme.colorText
import com.kotcrab.vis.ui.widget.VisTable
import com.kotcrab.vis.ui.widget.VisTextButton
import com.kotcrab.vis.ui.widget.VisTextField
import com.kotcrab.vis.ui.widget.color.ColorPicker
import com.kotcrab.vis.ui.widget.color.ColorPickerAdapter

/** Colour fields: the text field of a form with a swatch and a picker. */
class ColorFields : Disposable {
    private var picker: ColorPicker? = null

    /** [onPick] is told the text of a picked colour once, after [field] shows it. */
    fun actorFor(field: VisTextField, onPick: (String) -> Unit): VisTable {
        val swatch = Image(WhitePixel.region)
        fun showSwatch() {
            swatch.color = colorOf(field.text) ?: Color.CLEAR
        }
        showSwatch()
        field.addListener(listener { showSwatch() })
        val pick = VisTextButton("Pick…")
        pick.addListener(listener {
            open(pick, colorOf(field.text) ?: Color.WHITE) { picked ->
                // A programmatic change fires no listener: the swatch and the form are told here.
                field.text = colorText(picked)
                showSwatch()
                onPick(field.text)
            }
        })
        return VisTable().apply {
            add(field).growX()
            add(swatch).size(SWATCH_SIZE).pad(2f)
            add(pick)
        }
    }

    /** Closes an open picker: the field that it would write to is gone. */
    fun close() {
        picker?.remove()
    }

    override fun dispose() {
        close()
        picker?.dispose()
        picker = null
    }

    private fun open(anchor: Actor, initial: Color, onFinished: (Color) -> Unit) {
        val stage = anchor.stage ?: return
        val shown = picker ?: ColorPicker("Pick a colour").also { picker = it }
        shown.setColor(initial)
        shown.listener = object : ColorPickerAdapter() {
            override fun finished(newColor: Color) = onFinished(newColor)
        }
        stage.addActor(shown.fadeIn())
    }

    private fun listener(onChanged: () -> Unit) = object : ChangeListener() {
        override fun changed(event: ChangeEvent?, actor: Actor?) = onChanged()
    }

    private companion object {
        const val SWATCH_SIZE = 20f
    }
}
