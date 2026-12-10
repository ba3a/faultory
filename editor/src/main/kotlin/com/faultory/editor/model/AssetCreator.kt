package com.faultory.editor.model

import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection

sealed class CreateResult {
    data class Success(val newSelection: AssetSelection) : CreateResult()
    data class Collision(val message: String) : CreateResult()
    data class InvalidId(val message: String) : CreateResult()
}

/**
 * Starts a new catalog entry from scratch - the one way to add the first product, worker, machine,
 * terrain, tile, wall piece or style to an empty catalog, which Duplicate cannot do. The entry starts
 * from [CatalogCollection.blank].
 */
class AssetCreator(
    private val repository: AssetRepository,
    private val onMutated: () -> Unit = {},
) {
    fun create(collection: CatalogCollection<*>, id: String): CreateResult {
        if (id.isBlank()) return CreateResult.InvalidId("New id must not be blank")
        if (collection.contains(repository, id)) {
            val label = collection.label.replaceFirstChar(Char::uppercase)
            return CreateResult.Collision("$label id '$id' already exists")
        }
        add(collection, id)
        onMutated()
        return CreateResult.Success(collection.selectionOf(id))
    }

    private fun <T : Any> add(collection: CatalogCollection<T>, id: String) {
        collection.add(repository, collection.blank(repository, id))
    }
}
