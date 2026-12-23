package com.faultory.editor.ui.map

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.faultory.core.encounters.MonthDaySerializer
import com.faultory.editor.model.EditorSession
import com.faultory.editor.ui.scrollWhileHovered
import com.kotcrab.vis.ui.widget.VisCheckBox
import com.kotcrab.vis.ui.widget.VisLabel
import com.kotcrab.vis.ui.widget.VisScrollPane
import com.kotcrab.vis.ui.widget.VisSelectBox
import com.kotcrab.vis.ui.widget.VisTable
import com.kotcrab.vis.ui.widget.VisTextField
import java.time.format.DateTimeFormatter
import com.badlogic.gdx.utils.Array as GdxArray

/** Sets the state the preview runs under: each level's results, the triggered encounters and the date. */
class MapPreviewPanel(private val session: EditorSession, private val run: MapPreviewRun) : VisTable() {
    private val content = VisTable()
    private var shownIds: Pair<List<String>, List<String>>? = null

    init {
        content.top().left()
        val scroll = VisScrollPane(content).apply { setFadeScrollBars(false) }.scrollWhileHovered()
        add(scroll).grow()
    }

    override fun act(delta: Float) {
        super.act(delta)
        val document = session.document
        val ids = document.levelCatalog.levels.map { it.id } to document.encounterCatalog.encounters.map { it.id }
        if (ids == shownIds) return
        shownIds = ids
        rebuild(ids.first, ids.second)
    }

    private fun rebuild(levelIds: List<String>, encounterIds: List<String>) {
        content.clear()
        content.add(VisLabel("Date (MM-dd)")).left()
        content.add(dateField()).colspan(COLUMNS - 1).width(NUMBER_WIDTH).left().row()
        listOf("Level", "Stars", "Good", "Workers", "Automatic").forEach { content.add(VisLabel(it)).pad(PAD).left() }
        content.row()
        levelIds.forEach(::addLevelRow)
        if (encounterIds.isEmpty()) return
        content.add(VisLabel("Triggered encounters")).colspan(COLUMNS).left().padTop(PAD).row()
        encounterIds.forEach { id -> content.add(encounterBox(id)).colspan(COLUMNS).left().row() }
    }

    private fun addLevelRow(levelId: String) {
        content.add(VisLabel(levelId)).pad(PAD).left()
        content.add(starsBox(levelId)).pad(PAD)
        addNumber(levelId, { it.goodProducts }) { result, value -> result.copy(goodProducts = value) }
        addNumber(levelId, { it.workers }) { result, value -> result.copy(workers = value) }
        addNumber(levelId, { it.automaticProducers }) { result, value -> result.copy(automaticProducers = value) }
        content.row()
    }

    private fun starsBox(levelId: String): VisSelectBox<String> {
        val box = VisSelectBox<String>()
        box.items = GdxArray((0..MAX_STARS).map(Int::toString).toTypedArray())
        box.selectedIndex = run.state.result(levelId).stars
        box.addListener(changed { set(levelId) { it.copy(stars = box.selectedIndex) } })
        return box
    }

    private fun addNumber(levelId: String, read: (LevelResult) -> Int, write: (LevelResult, Int) -> LevelResult) {
        val field = VisTextField(read(run.state.result(levelId)).toString())
        field.textFieldFilter = VisTextField.TextFieldFilter.DigitsOnlyFilter()
        field.maxLength = MAX_DIGITS
        field.addListener(changed { set(levelId) { write(it, field.text.toIntOrNull() ?: 0) } })
        content.add(field).width(NUMBER_WIDTH).pad(PAD)
    }

    /** Text that is not yet a date leaves the date as it was. */
    private fun dateField(): VisTextField {
        val field = VisTextField(run.state.date.format(DATE))
        field.addListener(changed {
            MonthDaySerializer.parseOrNull(field.text)?.let { run.state = run.state.copy(date = it) }
        })
        return field
    }

    private fun encounterBox(id: String): VisCheckBox {
        val box = VisCheckBox(id)
        box.isChecked = id in run.state.triggeredEncounterIds
        box.addListener(changed {
            val triggered = run.state.triggeredEncounterIds
            run.state = run.state.copy(triggeredEncounterIds = if (box.isChecked) triggered + id else triggered - id)
        })
        return box
    }

    private fun set(levelId: String, change: (LevelResult) -> LevelResult) {
        run.state = run.state.withResult(levelId, change)
    }

    private fun changed(action: () -> Unit) = object : ChangeListener() {
        override fun changed(event: ChangeEvent?, actor: Actor?) = action()
    }

    private companion object {
        const val COLUMNS = 5
        const val PAD = 2f
        const val NUMBER_WIDTH = 56f
        const val MAX_STARS = 3
        /** Keeps a belt's cargo to a size the scene can hold. */
        const val MAX_DIGITS = 4
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd")
    }
}
