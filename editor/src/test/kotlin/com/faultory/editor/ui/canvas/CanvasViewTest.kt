package com.faultory.editor.ui.canvas

import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import kotlin.test.Test
import kotlin.test.assertEquals

class CanvasViewTest {
    private val view = CanvasView().apply { fit(TileRect(0, 0, 10, 10), 200f, 100f) }

    @Test
    fun `fit centres the area`() {
        assertEquals(50f, view.x(0f))
        assertEquals(0f, view.y(0f))
        assertEquals(TileCoordinate(0, 9), view.tileAt(55f, 95f))
    }

    @Test
    fun `an offset of half a tile picks the nearest corner`() {
        assertEquals(TileCoordinate(1, 9), view.tileAt(56f, 94f, offset = 0.5f))
        assertEquals(TileCoordinate(0, 9), view.tileAt(54f, 86f, offset = 0.5f))
    }

    @Test
    fun `pan moves the picture with the pointer`() {
        view.panBy(20f, -10f)

        assertEquals(70f, view.x(0f))
        assertEquals(-10f, view.y(0f))
    }

    @Test
    fun `zoom keeps the point under the pointer`() {
        view.zoomAt(100f, 50f, 2f)

        assertEquals(20f, view.pixelsPerTile)
        assertEquals(100f, view.x(5f))
        assertEquals(50f, view.y(5f))
    }
}
