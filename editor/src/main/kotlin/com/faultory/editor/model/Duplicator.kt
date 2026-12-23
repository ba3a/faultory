package com.faultory.editor.model

import com.faultory.editor.repository.AssetPaths
import com.faultory.editor.ui.tree.AssetSelection

sealed class DuplicateResult {
    data class Success(val newSelection: AssetSelection) : DuplicateResult()
    data class Collision(val message: String) : DuplicateResult()
    data class NotFound(val message: String) : DuplicateResult()
    data class InvalidId(val message: String) : DuplicateResult()
}

class Duplicator(private val document: EditorDocument) {
    fun duplicate(selection: AssetSelection, newId: String): DocumentEdit<DuplicateResult> {
        if (newId.isBlank()) return refused(DuplicateResult.InvalidId("New id must not be blank"))
        return when (selection) {
            is AssetSelection.Product -> duplicateEntry(ProductCollection, selection.id, newId)
            is AssetSelection.Worker -> duplicateEntry(WorkerCollection, selection.id, newId)
            is AssetSelection.Machine -> duplicateEntry(MachineCollection, selection.id, newId)
            is AssetSelection.Level -> duplicateLevel(selection.id, newId)
            is AssetSelection.Blueprint -> duplicateBlueprint(selection.shopAssetPath, newId)
            is AssetSelection.Scenery -> duplicateEntry(selection.kind.collection, selection.id, newId)
            is AssetSelection.MapElement -> duplicateEntry(selection.kind.collection, selection.id, newId)
            is AssetSelection.Encounter -> duplicateEntry(EncounterCollection, selection.id, newId)
            is AssetSelection.NamedCondition -> duplicateEntry(NamedConditionCollection, selection.id, newId)
            is AssetSelection.Hint -> duplicateEntry(HintCollection, selection.id, newId)
            is AssetSelection.Interaction -> duplicateEntry(InteractionCollection, selection.id, newId)
            AssetSelection.MapRoot, AssetSelection.TutorialRoot, AssetSelection.InteractionsRoot,
            is AssetSelection.InterfaceTexts ->
                refused(DuplicateResult.InvalidId("Only an entry of a list can be duplicated"))
        }
    }

    private fun refused(result: DuplicateResult) = DocumentEdit(result, document)

    private fun <T : Any> duplicateEntry(
        collection: CatalogCollection<T>,
        originalId: String,
        newId: String,
    ): DocumentEdit<DuplicateResult> {
        val label = collection.label.replaceFirstChar(Char::uppercase)
        val original = collection.find(document, originalId)
            ?: return refused(DuplicateResult.NotFound("$label '$originalId' not found"))
        if (collection.contains(document, newId)) {
            return refused(DuplicateResult.Collision("$label id '$newId' already exists"))
        }
        return DocumentEdit(
            DuplicateResult.Success(collection.selectionOf(newId)),
            collection.add(document, collection.withId(original, newId)),
        )
    }

    private fun duplicateLevel(originalId: String, newId: String): DocumentEdit<DuplicateResult> {
        val catalog = document.levelCatalog
        val original = catalog.levels.firstOrNull { it.id == originalId }
            ?: return refused(DuplicateResult.NotFound("Level '$originalId' not found"))
        if (catalog.levels.any { it.id == newId }) {
            return refused(DuplicateResult.Collision("Level id '$newId' already exists"))
        }
        val levels = catalog.levels + original.copy(id = newId)
        return DocumentEdit(
            DuplicateResult.Success(AssetSelection.Level(newId)),
            document.copy(levelCatalog = catalog.copy(levels = levels)),
        )
    }

    private fun duplicateBlueprint(shopAssetPath: String, newId: String): DocumentEdit<DuplicateResult> {
        val original = document.blueprints[shopAssetPath]
            ?: return refused(DuplicateResult.NotFound("Blueprint '$shopAssetPath' not found"))
        val newPath = "${AssetPaths.shopsDir}/$newId.${AssetPaths.blueprintExtension}"
        if (newPath in document.blueprints) {
            return refused(DuplicateResult.Collision("Blueprint at '$newPath' already exists"))
        }
        if (document.blueprints.values.any { it.id == newId }) {
            return refused(DuplicateResult.Collision("Blueprint id '$newId' already exists"))
        }
        return DocumentEdit(
            DuplicateResult.Success(AssetSelection.Blueprint(newPath)),
            document.copy(blueprints = document.blueprints + (newPath to original.copy(id = newId))),
        )
    }
}
