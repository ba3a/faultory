package com.faultory.editor.model

import com.faultory.core.graphics.InteractionDefinition
import com.faultory.editor.ui.tree.AssetSelection

/** The worker interactions. */
object InteractionCollection : CatalogCollection<InteractionDefinition>("interaction", "Interactions") {
    override fun entries(document: EditorDocument) = document.interactionCatalog.interactions

    override fun store(document: EditorDocument, entries: List<InteractionDefinition>) =
        document.copy(interactionCatalog = document.interactionCatalog.copy(interactions = entries))

    override fun idOf(entry: InteractionDefinition) = entry.id

    override fun withId(entry: InteractionDefinition, id: String) = entry.copy(id = id)

    override fun blank(document: EditorDocument, id: String) = InteractionDefinition(
        id = id,
        initiatorAction = "${id}_give",
        recipientAction = "${id}_take",
        durationSeconds = 1f,
    )

    override fun selectionOf(id: String): AssetSelection = AssetSelection.Interaction(id)
}
