package com.faultory.editor.model

import com.faultory.core.tutorial.HintDefinition
import com.faultory.core.tutorial.HintGesture
import com.faultory.core.tutorial.HintSituation
import com.faultory.core.tutorial.HintSkill
import com.faultory.core.tutorial.HintTarget
import com.faultory.editor.ui.tree.AssetSelection

/** The tutorial hints. */
object HintCollection : CatalogCollection<HintDefinition>("hint", "Tutorial") {
    override fun entries(document: EditorDocument) = document.hintCatalog.hints

    override fun store(document: EditorDocument, entries: List<HintDefinition>) =
        document.copy(hintCatalog = document.hintCatalog.copy(hints = entries))

    override fun idOf(entry: HintDefinition) = entry.id

    override fun withId(entry: HintDefinition, id: String) = entry.copy(id = id)

    /** It shows on no level until it is given one. */
    override fun blank(document: EditorDocument, id: String) = HintDefinition(
        id = id,
        skill = HintSkill.PLACE_PRODUCER,
        levels = emptyList(),
        situation = HintSituation.NO_PRODUCER_PLACED,
        target = HintTarget.CARDS,
        gesture = HintGesture.CLICK,
        priority = 0,
    )

    override fun selectionOf(id: String): AssetSelection = AssetSelection.Hint(id)
}

/** Replaces the level [oldId] in every hint with [newId], or drops it when [newId] is null. */
fun EditorDocument.withHintLevel(oldId: String, newId: String?): EditorDocument = copy(
    hintCatalog = hintCatalog.copy(
        hints = hintCatalog.hints.map { hint ->
            if (oldId !in hint.levels) hint
            else hint.copy(levels = hint.levels.mapNotNull { if (it == oldId) newId else it })
        }
    )
)
