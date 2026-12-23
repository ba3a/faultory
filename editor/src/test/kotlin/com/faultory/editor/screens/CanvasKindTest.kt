package com.faultory.editor.screens

import com.faultory.editor.model.MapElementKind
import com.faultory.editor.ui.tree.AssetSelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CanvasKindTest {
    @Test
    fun `a blueprint opens the shop canvas and the map opens the map canvas`() {
        assertEquals(CanvasKind.SHOP, CanvasKind.of(AssetSelection.Blueprint("shops/wheel-works.json")))
        assertEquals(CanvasKind.MAP, CanvasKind.of(AssetSelection.MapRoot))
        assertEquals(CanvasKind.MAP, CanvasKind.of(AssetSelection.MapElement(MapElementKind.BELT, "belt")))
        assertNull(CanvasKind.of(AssetSelection.Level("wheel-works")))
        assertNull(CanvasKind.of(null))
    }
}
