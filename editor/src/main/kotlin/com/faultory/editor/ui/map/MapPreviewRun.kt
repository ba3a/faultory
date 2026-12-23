package com.faultory.editor.ui.map

import com.faultory.editor.model.EditorSession
import java.time.MonthDay

/**
 * The canvas's preview switch. While it is on, the scene starts again whenever the document or
 * [state] changes, so it always shows both as they stand.
 */
class MapPreviewRun(
    private val session: EditorSession,
    var state: MapPreviewState = MapPreviewState(MonthDay.now()),
) {
    var isOn = false

    /** Why there is no preview although it is on. */
    var message: String? = null
        private set

    private var shown: MapPreview? = null
    private var failed: Pair<Any, MapPreviewState>? = null

    /** Moves the scene on by [deltaSeconds]; null while the preview is off or cannot run. */
    fun update(deltaSeconds: Float): MapPreview? {
        if (!isOn) {
            shown = null
            failed = null
            message = null
            return null
        }
        val document = session.document
        failed?.let { (of, under) -> if (of === document && under == state) return null }
        return try {
            val current = shown?.takeIf { it.document === document && it.state == state } ?: state.preview(document)
            current.scene.update(deltaSeconds)
            message = null
            failed = null
            current.also { shown = it }
        } catch (error: IllegalStateException) {
            // The unsaved document may not hold together yet, as with a reference to a missing condition.
            shown = null
            failed = document to state
            message = "No preview: ${error.message}"
            null
        }
    }

    /** The preview as of the last [update]. */
    val current: MapPreview? get() = shown.takeIf { isOn }
}
