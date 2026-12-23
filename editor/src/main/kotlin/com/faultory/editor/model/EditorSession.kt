package com.faultory.editor.model

import com.faultory.core.content.LevelDefinition
import com.faultory.core.shop.ShopBlueprint
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.SelectionBus

/** The open project: the current [document], its undo [history] and what of it is on disk. */
class EditorSession(
    val repository: AssetRepository,
    private val bus: SelectionBus = SelectionBus,
) {

    private val dirtyListeners = mutableListOf<(Boolean) -> Unit>()
    private val structureListeners = mutableListOf<() -> Unit>()

    var document: EditorDocument = repository.load()
        private set

    private var savedDocument = document
    private var notifiedDirty = false

    val history = EditorHistory()

    val isDirty: Boolean get() = document != savedDocument

    fun addDirtyListener(listener: (Boolean) -> Unit) {
        dirtyListeners += listener
        listener(isDirty)
    }

    fun removeDirtyListener(listener: (Boolean) -> Unit) {
        dirtyListeners.remove(listener)
    }

    fun addStructureListener(listener: () -> Unit) {
        structureListeners += listener
    }

    fun removeStructureListener(listener: () -> Unit) {
        structureListeners.remove(listener)
    }

    fun save() {
        history.endEdit()
        repository.write(document, savedDocument)
        savedDocument = document
        notifyDirty()
    }

    /** Replaces everything with [replacement], writes it at once and forgets the history. */
    fun restore(replacement: EditorDocument) {
        repository.write(replacement, savedDocument)
        savedDocument = replacement
        history.clear()
        bus.discardHeld()
        show(replacement)
        bus.select(null)
        fireStructureChanged()
    }

    fun undo() {
        val step = history.undo() ?: return
        revisit(step.before, step.selectionBefore)
    }

    fun redo() {
        val step = history.redo() ?: return
        revisit(step.after, step.selectionAfter)
    }

    /** The one way to change the document: one history step, unless the history merges it. */
    fun edit(selectionAfter: AssetSelection? = bus.current, change: (EditorDocument) -> EditorDocument): Boolean {
        val before = document
        val after = change(before)
        if (after == before) return false
        history.record(EditorHistory.Step(before, after, bus.current, selectionAfter))
        show(after)
        return true
    }

    fun <T : Any> update(collection: CatalogCollection<T>, originalId: String, updated: T) {
        edit { collection.replace(it, originalId, updated) }
    }

    /** Tells the tree when the level's shop changes, which moves a blueprint in or out of use. */
    fun updateLevel(originalId: String, updated: LevelDefinition) {
        val shopBefore = LevelCollection.find(document, originalId)?.shopAssetPath
        val isChanged = edit { document ->
            val levels = document.levelCatalog.levels.map { if (it.id == originalId) updated else it }
            document.copy(levelCatalog = document.levelCatalog.copy(levels = levels))
        }
        if (isChanged && updated.shopAssetPath != shopBefore) fireStructureChanged()
    }

    fun updateBlueprint(shopAssetPath: String, updated: ShopBlueprint) {
        edit { document ->
            if (shopAssetPath !in document.blueprints) return@edit document
            document.copy(blueprints = document.blueprints + (shopAssetPath to updated))
        }
    }

    /** Copies [selection] under [newId] and tells the tree, which has to show the copy. */
    fun duplicate(selection: AssetSelection, newId: String): DuplicateResult =
        applyStructural(Duplicator(document).duplicate(selection, newId)) {
            (it as? DuplicateResult.Success)?.newSelection
        }

    /** Adds a blank entry named [id] to [collection] and tells the tree, which has to show it. */
    fun create(collection: CatalogCollection<*>, id: String): CreateResult =
        applyStructural(AssetCreator(document).create(collection, id)) {
            (it as? CreateResult.Success)?.newSelection
        }

    /** Adds [entry] to [collection] as one step and tells the tree. */
    fun <T : Any> add(collection: CatalogCollection<T>, entry: T) {
        val selection = collection.selectionOf(collection.idOf(entry))
        applyStructural(DocumentEdit(Unit, collection.add(document, entry))) { selection }
    }

    /** Adds a language with an empty text file. A file that is already there is not overwritten. */
    fun addLanguage(tag: String, displayName: String): AddLanguageResult {
        val outcome = document.addLanguage(tag, displayName)
        val isUnlisted = outcome.result == AddLanguageResult.Success && tag !in savedDocument.interfaceTexts
        if (isUnlisted && repository.hasInterfaceTexts(tag)) {
            return AddLanguageResult.Refused("i18n/ui/$tag.json already exists. Move it away first.")
        }
        return applyStructural(outcome) { bus.current }
    }

    fun rename(selection: AssetSelection, newId: String): RenameResult =
        applyStructural(IdRenamer(document).rename(selection, newId)) {
            (it as? RenameResult.Success)?.newSelection
        }

    fun delete(selection: AssetSelection): DeleteResult =
        applyStructural(IdDeleter(document).delete(selection)) { null }

    /** Adds the belt of a supply link along the proposed route, as one step, and tells the tree. */
    fun proposeBelt(fromLevelId: String, toLevelId: String): BeltRoute {
        val outcome = BeltRouteProposer.addBelt(document, fromLevelId, toLevelId)
        return applyStructural(outcome) {
            (it as? BeltRoute.Found)?.let { BeltCollection.selectionOf(outcome.document.factoryMap.belts.last().id) }
        }
    }

    private fun <R> applyStructural(outcome: DocumentEdit<R>, selectionAfter: (R) -> AssetSelection?): R {
        history.endEdit()
        if (edit(selectionAfter(outcome.result)) { outcome.document }) fireStructureChanged()
        return outcome.result
    }

    private fun revisit(target: EditorDocument, selection: AssetSelection?) {
        show(target)
        bus.select(selection)
        fireStructureChanged()
    }

    private fun show(next: EditorDocument) {
        document = next
        notifyDirty()
    }

    private fun notifyDirty() {
        val dirty = isDirty
        if (notifiedDirty == dirty) return
        notifiedDirty = dirty
        dirtyListeners.toList().forEach { it(dirty) }
    }

    private fun fireStructureChanged() {
        structureListeners.toList().forEach { it() }
    }
}
