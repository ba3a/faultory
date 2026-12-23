package com.faultory.editor.screens

import com.faultory.editor.ui.tree.AssetSelection

/** The canvas that stands between the tree and the inspector. */
enum class CanvasKind {
    MAP,
    SHOP;

    companion object {
        /** The canvas for [selection]; null when the inspector stands alone. */
        fun of(selection: AssetSelection?): CanvasKind? = when (selection) {
            AssetSelection.MapRoot, is AssetSelection.MapElement -> MAP
            is AssetSelection.Blueprint -> SHOP
            else -> null
        }
    }
}
