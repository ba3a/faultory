package com.faultory.core.graphics

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.theme.UiTheme
import kotlin.test.Test
import kotlin.test.assertEquals

class NinePatchLayoutTest {
    private val insets = UiTheme.Insets(left = 3, right = 5, top = 2, bottom = 4)

    private fun pieces(width: Float, height: Float) =
        NinePatchLayout.pieces(20, 16, insets, Rectangle(100f, 50f, width, height))

    @Test
    fun `corners keep their size at every size`() {
        for ((width, height) in listOf(20f to 16f, 64f to 40f, 500f to 300f, 1280f to 24f)) {
            val corners = pieces(width, height).filter { it.sourceWidth != 12 && it.sourceHeight != 10 }

            assertEquals(
                listOf(3f to 2f, 5f to 2f, 3f to 4f, 5f to 4f),
                corners.map { it.width to it.height },
                "${width}x$height"
            )
        }
    }

    @Test
    fun `the pieces cover the area, the top source row at the top`() {
        val pieces = pieces(100f, 60f)

        assertEquals(9, pieces.size)
        assertEquals(NinePatchPiece(0, 0, 3, 2, 100f, 108f, 3f, 2f), pieces.first())
        assertEquals(NinePatchPiece(3, 2, 12, 10, 103f, 54f, 92f, 54f), pieces[4])
        assertEquals(NinePatchPiece(15, 12, 5, 4, 195f, 50f, 5f, 4f), pieces.last())
    }

    @Test
    fun `an area smaller than the corners shrinks them in proportion`() {
        val pieces = pieces(4f, 3f)

        assertEquals(listOf(1.5f to 1f, 2.5f to 1f, 1.5f to 2f, 2.5f to 2f), pieces.map { it.width to it.height })
    }

    @Test
    fun `insets larger than the frame are cut to it`() {
        val pieces = NinePatchLayout.pieces(4, 4, UiTheme.Insets(9, 9, -1, 0), Rectangle(0f, 0f, 40f, 40f))

        assertEquals(listOf(NinePatchPiece(0, 0, 4, 4, 0f, 0f, 4f, 40f)), pieces)
    }
}
