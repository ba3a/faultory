package com.faultory.editor.ui.canvas

import com.faultory.core.shop.TileRect
import kotlin.test.Test
import kotlin.test.assertEquals

class RectEditsTest {
    @Test
    fun `union holds both rects`() {
        val union = TileRect(-2, 1, 3, 2).union(TileRect(4, -1, 1, 1))

        assertEquals(TileRect(-2, -1, 7, 4), union)
    }
}
