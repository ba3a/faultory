package com.faultory.editor.ui.dialogs

import com.badlogic.gdx.scenes.scene2d.Stage
import com.faultory.editor.model.DuplicateResult
import com.faultory.editor.ui.tree.AssetSelection

object DuplicateDialog {
    fun open(
        stage: Stage,
        selection: AssetSelection,
        duplicate: (AssetSelection, String) -> DuplicateResult,
        onSuccess: (AssetSelection) -> Unit,
    ) {
        val name = selection.name
        if (name == null || selection is AssetSelection.InterfaceTexts) {
            ConfirmDialog.info(stage, "Duplicate failed", "Only an entry of a list can be duplicated")
            return
        }
        // A blueprint is named by its path; its new id starts from the file name.
        val id = if (selection is AssetSelection.Blueprint) {
            name.substringAfterLast('/').substringBeforeLast('.')
        } else {
            name
        }
        NewIdDialog(
            title = "Duplicate ${selection.typeName.replaceFirstChar(Char::uppercase)}",
            prompt = "New ${selection.typeName} id:",
            initialValue = suggest(id),
            onConfirm = { newId ->
                when (val result = duplicate(selection, newId)) {
                    is DuplicateResult.Success -> onSuccess(result.newSelection)
                    is DuplicateResult.Collision ->
                        ConfirmDialog.info(stage, "Duplicate failed", result.message)
                    is DuplicateResult.NotFound ->
                        ConfirmDialog.info(stage, "Duplicate failed", result.message)
                    is DuplicateResult.InvalidId ->
                        ConfirmDialog.info(stage, "Duplicate failed", result.message)
                    is DuplicateResult.Refused ->
                        ConfirmDialog.info(stage, "Duplicate failed", result.message)
                }
            },
        ).showOn(stage)
    }

    private fun suggest(id: String): String = if (id.isBlank()) "copy" else "$id-copy"
}
