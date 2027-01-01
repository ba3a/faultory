package com.faultory.editor.model

import com.faultory.editor.ui.tree.AssetSelection

/**
 * One flat, id-keyed catalog seen as what the editor's per-asset machinery needs - list, find,
 * replace, add, remove, re-id, and a blank entry to create - so the tree, creation and duplication
 * handle every such catalog through one code path instead of one copy per catalog.
 */
abstract class CatalogCollection<T : Any>(val label: String, val pluralLabel: String) {
    abstract fun entries(document: EditorDocument): List<T>

    protected abstract fun store(document: EditorDocument, entries: List<T>): EditorDocument

    abstract fun idOf(entry: T): String

    abstract fun withId(entry: T, id: String): T

    /** A fresh entry named [id], filled with defaults that need the least fixing to be valid. */
    abstract fun blank(document: EditorDocument, id: String): T

    /** Why no new entry can take [id], besides an entry of that name; null when it can. */
    open fun refusal(document: EditorDocument, id: String): CreateResult? = null

    /** [document] with a new entry named [id] and everything that it cannot do without. */
    open fun create(document: EditorDocument, id: String): EditorDocument = add(document, blank(document, id))

    /** What the tree and inspector select to show the entry named [id]. */
    abstract fun selectionOf(id: String): AssetSelection

    fun ids(document: EditorDocument): List<String> = entries(document).map(::idOf)

    fun find(document: EditorDocument, id: String): T? = entries(document).firstOrNull { idOf(it) == id }

    fun contains(document: EditorDocument, id: String): Boolean = find(document, id) != null

    /** Replaces the entry currently named [id]; the same document when there is none. */
    fun replace(document: EditorDocument, id: String, updated: T): EditorDocument {
        val entries = entries(document)
        val index = entries.indexOfFirst { idOf(it) == id }
        if (index < 0) return document
        return store(document, entries.toMutableList().also { it[index] = updated })
    }

    fun add(document: EditorDocument, entry: T): EditorDocument = store(document, entries(document) + entry)

    fun remove(document: EditorDocument, id: String): EditorDocument =
        store(document, entries(document).filterNot { idOf(it) == id })

    companion object {
        /** Every catalog an author can add an entry to, in the order the editor offers them. */
        val creatable: List<CatalogCollection<*>>
            get() = listOf(
                ProductCollection,
                WorkerCollection,
                MachineCollection,
                CostumeCollection,
                VisitorCollection,
                LevelCollection
            ) +
                SceneryKind.entries.map { it.collection } +
                MapElementKind.entries.map { it.collection } +
                listOf(EncounterCollection, NamedConditionCollection, HintCollection, InteractionCollection)
    }
}
