package com.faultory.editor.model

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.ProductDefinition
import com.faultory.core.content.WorkerProfile
import com.faultory.core.shop.ShopBlueprint
import com.faultory.editor.i18n.TranslationStore
import com.faultory.editor.repository.AssetRepository

class EditorSession(
    val repository: AssetRepository,
    val translationStore: TranslationStore = TranslationStore(repository.rootPath),
) {

    private val listeners = mutableListOf<(Boolean) -> Unit>()
    private val structureListeners = mutableListOf<() -> Unit>()

    var isDirty: Boolean = false
        private set

    fun addDirtyListener(listener: (Boolean) -> Unit) {
        listeners += listener
        listener(isDirty)
    }

    fun removeDirtyListener(listener: (Boolean) -> Unit) {
        listeners.remove(listener)
    }

    fun addStructureListener(listener: () -> Unit) {
        structureListeners += listener
    }

    fun removeStructureListener(listener: () -> Unit) {
        structureListeners.remove(listener)
    }

    private fun fireStructureChanged() {
        structureListeners.toList().forEach { it() }
    }

    fun save() {
        repository.writeAll()
        translationStore.flush()
        setDirty(false)
    }

    fun updateProduct(originalId: String, updated: ProductDefinition) {
        val catalog = repository.shopCatalog
        val index = catalog.products.indexOfFirst { it.id == originalId }
        if (index < 0) return
        val products = catalog.products.toMutableList()
        products[index] = updated
        repository.shopCatalog = catalog.copy(products = products)
        markDirty()
    }

    fun updateWorker(originalId: String, updated: WorkerProfile) {
        val catalog = repository.shopCatalog
        val index = catalog.workers.indexOfFirst { it.id == originalId }
        if (index < 0) return
        val workers = catalog.workers.toMutableList()
        workers[index] = updated
        repository.shopCatalog = catalog.copy(workers = workers)
        markDirty()
    }

    fun updateMachine(originalId: String, updated: MachineSpec) {
        val catalog = repository.shopCatalog
        val index = catalog.machines.indexOfFirst { it.id == originalId }
        if (index < 0) return
        val machines = catalog.machines.toMutableList()
        machines[index] = updated
        repository.shopCatalog = catalog.copy(machines = machines)
        markDirty()
    }

    fun updateLevel(originalId: String, updated: LevelDefinition) {
        val catalog = repository.levelCatalog
        val index = catalog.levels.indexOfFirst { it.id == originalId }
        if (index < 0) return
        val levels = catalog.levels.toMutableList()
        levels[index] = updated
        repository.levelCatalog = catalog.copy(levels = levels)
        markDirty()
    }

    fun updateBlueprint(shopAssetPath: String, updated: ShopBlueprint) {
        if (!repository.blueprints.containsKey(shopAssetPath)) return
        repository.blueprints[shopAssetPath] = updated
        markDirty()
    }

    fun <T : Any> updateScenery(collection: SceneryCollection<T>, originalId: String, updated: T) {
        if (collection.replace(repository, originalId, updated)) markDirty()
    }

    /** Copies [selection] under [newId] and tells the tree, which has to show the copy. */
    fun duplicate(selection: com.faultory.editor.ui.tree.AssetSelection, newId: String): DuplicateResult {
        val result = Duplicator(repository) { markDirty() }.duplicate(selection, newId)
        if (result is DuplicateResult.Success) fireStructureChanged()
        return result
    }

    /** Adds a blank entry named [id] to [collection] and tells the tree, which has to show it. */
    fun create(collection: CatalogCollection<*>, id: String): CreateResult {
        val result = AssetCreator(repository) { markDirty() }.create(collection, id)
        if (result is CreateResult.Success) fireStructureChanged()
        return result
    }

    fun rename(selection: com.faultory.editor.ui.tree.AssetSelection, newId: String): RenameResult {
        val result = IdRenamer(repository, translationStore) { markDirty() }.rename(selection, newId)
        if (result is RenameResult.Success) fireStructureChanged()
        return result
    }

    fun delete(selection: com.faultory.editor.ui.tree.AssetSelection): DeleteResult {
        val result = IdDeleter(repository, translationStore) { markDirty() }.delete(selection)
        if (result is DeleteResult.Success) fireStructureChanged()
        return result
    }

    fun markDirty() {
        setDirty(true)
    }

    private fun setDirty(value: Boolean) {
        if (isDirty == value) return
        isDirty = value
        listeners.toList().forEach { it(value) }
    }
}
