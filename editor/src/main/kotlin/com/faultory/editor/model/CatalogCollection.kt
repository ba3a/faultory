package com.faultory.editor.model

import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection

/**
 * One flat, id-keyed catalog seen as what the editor's per-asset machinery needs - list, find,
 * replace, add, remove, re-id, and a blank entry to create - so the tree, creation and duplication
 * handle every such catalog through one code path instead of one copy per catalog.
 */
abstract class CatalogCollection<T : Any>(val label: String, val pluralLabel: String) {
    abstract fun entries(repository: AssetRepository): List<T>

    protected abstract fun store(repository: AssetRepository, entries: List<T>)

    abstract fun idOf(entry: T): String

    abstract fun withId(entry: T, id: String): T

    /** A fresh entry named [id], filled with defaults that need the least fixing to be valid. */
    abstract fun blank(repository: AssetRepository, id: String): T

    /** What the tree and inspector select to show the entry named [id]. */
    abstract fun selectionOf(id: String): AssetSelection

    fun ids(repository: AssetRepository): List<String> = entries(repository).map(::idOf)

    fun find(repository: AssetRepository, id: String): T? = entries(repository).firstOrNull { idOf(it) == id }

    fun contains(repository: AssetRepository, id: String): Boolean = find(repository, id) != null

    /** Replaces the entry currently named [id]; false when there is none. */
    fun replace(repository: AssetRepository, id: String, updated: T): Boolean {
        val entries = entries(repository)
        val index = entries.indexOfFirst { idOf(it) == id }
        if (index < 0) return false
        store(repository, entries.toMutableList().also { it[index] = updated })
        return true
    }

    fun add(repository: AssetRepository, entry: T) {
        store(repository, entries(repository) + entry)
    }

    fun remove(repository: AssetRepository, id: String): Boolean {
        val entries = entries(repository)
        val kept = entries.filterNot { idOf(it) == id }
        if (kept.size == entries.size) return false
        store(repository, kept)
        return true
    }

    companion object {
        /** Every catalog an author can add an entry to, in the order the editor offers them. */
        val creatable: List<CatalogCollection<*>>
            get() = listOf(ProductCollection, WorkerCollection, MachineCollection) +
                SceneryKind.entries.map { it.collection }
    }
}
