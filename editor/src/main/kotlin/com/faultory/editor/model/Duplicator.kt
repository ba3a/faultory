package com.faultory.editor.model

import com.faultory.editor.repository.AssetPaths
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection

sealed class DuplicateResult {
    data class Success(val newSelection: AssetSelection) : DuplicateResult()
    data class Collision(val message: String) : DuplicateResult()
    data class NotFound(val message: String) : DuplicateResult()
    data class InvalidId(val message: String) : DuplicateResult()
}

class Duplicator(
    private val repository: AssetRepository,
    private val onMutated: () -> Unit = {},
) {
    fun duplicate(selection: AssetSelection, newId: String): DuplicateResult {
        if (newId.isBlank()) {
            return DuplicateResult.InvalidId("New id must not be blank")
        }
        return when (selection) {
            is AssetSelection.Product -> duplicateEntry(ProductCollection, selection.id, newId)
            is AssetSelection.Worker -> duplicateEntry(WorkerCollection, selection.id, newId)
            is AssetSelection.Machine -> duplicateEntry(MachineCollection, selection.id, newId)
            is AssetSelection.Level -> duplicateLevel(selection.id, newId)
            is AssetSelection.Blueprint -> duplicateBlueprint(selection.shopAssetPath, newId)
            is AssetSelection.Scenery -> duplicateEntry(selection.kind.collection, selection.id, newId)
        }
    }

    private fun <T : Any> duplicateEntry(
        collection: CatalogCollection<T>,
        originalId: String,
        newId: String,
    ): DuplicateResult {
        val label = collection.label.replaceFirstChar(Char::uppercase)
        val original = collection.find(repository, originalId)
            ?: return DuplicateResult.NotFound("$label '$originalId' not found")
        if (collection.contains(repository, newId)) {
            return DuplicateResult.Collision("$label id '$newId' already exists")
        }
        collection.add(repository, collection.withId(original, newId))
        onMutated()
        return DuplicateResult.Success(collection.selectionOf(newId))
    }

    private fun duplicateLevel(originalId: String, newId: String): DuplicateResult {
        val catalog = repository.levelCatalog
        val original = catalog.levels.firstOrNull { it.id == originalId }
            ?: return DuplicateResult.NotFound("Level '$originalId' not found")
        if (catalog.levels.any { it.id == newId }) {
            return DuplicateResult.Collision("Level id '$newId' already exists")
        }
        val duplicate = original.copy(id = newId)
        repository.levelCatalog = catalog.copy(levels = catalog.levels + duplicate)
        onMutated()
        return DuplicateResult.Success(AssetSelection.Level(newId))
    }

    private fun duplicateBlueprint(shopAssetPath: String, newId: String): DuplicateResult {
        val original = repository.blueprints[shopAssetPath]
            ?: return DuplicateResult.NotFound("Blueprint '$shopAssetPath' not found")
        val newPath = "${AssetPaths.shopsDir}/$newId.${AssetPaths.blueprintExtension}"
        if (repository.blueprints.containsKey(newPath)) {
            return DuplicateResult.Collision("Blueprint at '$newPath' already exists")
        }
        if (repository.blueprints.values.any { it.id == newId }) {
            return DuplicateResult.Collision("Blueprint id '$newId' already exists")
        }
        val duplicate = original.copy(id = newId)
        repository.blueprints[newPath] = duplicate
        onMutated()
        return DuplicateResult.Success(AssetSelection.Blueprint(newPath))
    }
}
