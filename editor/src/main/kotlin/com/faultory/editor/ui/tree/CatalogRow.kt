package com.faultory.editor.ui.tree

import com.faultory.editor.model.CatalogCollection

/** One row under a catalog group in the asset tree, kept free of scene2d so the tree's content is testable. */
sealed interface CatalogRow {
    /** An existing entry, selected on click. */
    data class Entry(val id: String, val selection: AssetSelection) : CatalogRow

    /** Starts a new entry in [collection] on click. */
    data class Create(val collection: CatalogCollection<*>) : CatalogRow
}
