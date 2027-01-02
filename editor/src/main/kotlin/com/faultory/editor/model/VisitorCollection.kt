package com.faultory.editor.model

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.VisitorDefinition
import com.faultory.core.content.VisitorGroup
import com.faultory.core.content.WaveContent
import com.faultory.editor.ui.tree.AssetSelection

/** The kinds of visitor that a wave can bring. */
object VisitorCollection : CatalogCollection<VisitorDefinition>("visitor", "Visitors") {
    override fun entries(document: EditorDocument) = document.visitorCatalog.visitors

    override fun store(document: EditorDocument, entries: List<VisitorDefinition>) =
        document.copy(visitorCatalog = document.visitorCatalog.copy(visitors = entries))

    override fun idOf(entry: VisitorDefinition) = entry.id

    override fun withId(entry: VisitorDefinition, id: String) = entry.copy(id = id)

    override fun blank(document: EditorDocument, id: String) = VisitorDefinition(
        id = id,
        workerId = document.shopCatalog.workers.firstOrNull()?.id.orEmpty(),
        visitSeconds = BLANK_VISIT_SECONDS,
    )

    override fun selectionOf(id: String): AssetSelection = AssetSelection.Visitor(id)

    private const val BLANK_VISIT_SECONDS = 30f
}

/** Replaces the visitor kind [oldId] in every wave with [newId], or drops its groups when [newId] is null. */
fun EditorDocument.withWaveVisitor(oldId: String, newId: String?): EditorDocument = copy(
    levelCatalog = levelCatalog.copy(
        levels = levelCatalog.levels.map { level ->
            level.withVisitorGroups { group ->
                if (group.kindId != oldId) group else newId?.let { group.copy(kindId = it) }
            }
        }
    )
)

private fun LevelDefinition.withVisitorGroups(rewrite: (VisitorGroup) -> VisitorGroup?): LevelDefinition = copy(
    waves = waves.map { wave ->
        when (val content = wave.content) {
            is WaveContent.Visitors -> wave.copy(content = content.copy(groups = content.groups.mapNotNull(rewrite)))
            is WaveContent.MachineUpdate -> wave
        }
    }
)

/** The worker [oldId] that gives visitors their look, under its new name. */
fun EditorDocument.withVisitorWorker(oldId: String, newId: String): EditorDocument = copy(
    visitorCatalog = visitorCatalog.copy(
        visitors = visitorCatalog.visitors.map { if (it.workerId == oldId) it.copy(workerId = newId) else it }
    )
)
