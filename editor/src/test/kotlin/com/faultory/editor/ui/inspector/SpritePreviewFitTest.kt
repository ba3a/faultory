package com.faultory.editor.ui.inspector

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpritePreviewFitTest {
    @Test
    fun `a tall sprite fills the height and centres horizontally`() {
        val fit = SpritePreviewFit(regionWidth = 40, regionHeight = 60, width = 72f, height = 72f)

        assertEquals(1.2f, fit.scale)
        assertEquals(48f, fit.drawWidth)
        assertEquals(72f, fit.drawHeight)
        assertEquals(12f, fit.offsetX)
        assertEquals(0f, fit.offsetY)
    }

    /**
     * Sockets are authored by clicking the preview, so a click must map back to the sprite pixel the
     * crosshair is drawn at. The mapping is in preview-local space only: it takes no actor position,
     * which is what stopped the panel's on-screen position leaking into every socket.
     */
    @Test
    fun `a click maps back to the sprite pixel drawn under it`() {
        val fit = SpritePreviewFit(regionWidth = 40, regionHeight = 60, width = 72f, height = 72f)

        assertEquals(20f, fit.spriteX(fit.localX(20f)), TOLERANCE)
        assertEquals(30f, fit.spriteY(fit.localY(30f)), TOLERANCE)
        // The preview's corners map inside or at the edge of the sprite, never hundreds of pixels off.
        assertEquals(20f, fit.spriteX(36f), TOLERANCE)
        assertEquals(0f, fit.spriteY(0f), TOLERANCE)
        assertEquals(60f, fit.spriteY(72f), TOLERANCE)
    }

    @Test
    fun `nothing fits into nothing`() {
        assertTrue(SpritePreviewFit(regionWidth = 0, regionHeight = 60, width = 72f, height = 72f).isEmpty)
        assertTrue(SpritePreviewFit(regionWidth = 40, regionHeight = 60, width = 0f, height = 72f).isEmpty)
    }

    private companion object {
        const val TOLERANCE = 0.0001f
    }
}
