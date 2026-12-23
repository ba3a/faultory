package com.faultory.editor.ui.tree

import com.badlogic.gdx.scenes.scene2d.ui.Tree
import com.faultory.editor.model.CatalogCollection
import com.kotcrab.vis.ui.widget.VisLabel

/**
 * A row of the asset tree. A row with a [selection] opens that asset; a row with a [createIn] is an
 * action that starts a new entry in that catalog, and is never itself selected, as is the row that
 * [addsLanguage].
 */
class AssetTreeNode(
    val label: String,
    val selection: AssetSelection?,
    val isLink: Boolean = false,
    val createIn: CatalogCollection<*>? = null,
    val addsLanguage: Boolean = false,
) : Tree.Node<AssetTreeNode, AssetSelection, VisLabel>(VisLabel(label)) {

    init {
        isSelectable = selection != null
        if (selection != null) {
            value = selection
        }
    }
}
