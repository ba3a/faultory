package com.faultory.core.screens.factorymap

import com.badlogic.gdx.math.Rectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapCardLayoutTest {
    @Test
    fun `buttons and lines fit the card and a locked hint sits below the greyed Play`() {
        val card = MapCardLayout.of(
            CardText("T", "S", "B", stars = 2, hint = "Locked", playLabel = "Play", isPlayEnabled = false)
        ) { _, _ -> 20f }

        val play = card.buttons.single()
        assertFalse(play.isEnabled)
        val hintTop = card.height - card.lines.last().top
        assertTrue(hintTop <= play.bounds.y)
        assertTrue(card.lines.all { it.top >= 0f && it.top + 20f <= card.height })
        assertTrue(play.bounds.y + play.bounds.height <= card.height)
    }

    @Test
    fun `the card goes beside, above or below its building but never over it`() {
        val anchors = listOf(
            Rectangle(100f, 300f, 360f, 280f),
            Rectangle(1300f, 300f, 360f, 280f),
            Rectangle(100f, 100f, 1400f, 200f),
            Rectangle(100f, 600f, 1400f, 280f),
            Rectangle(-200f, -100f, 360f, 280f)
        )
        for (anchor in anchors) {
            val card = assertNotNull(CardPlacement.place(anchor, 360f, 300f, 1600f, 900f), "$anchor")

            assertFalse(card.overlaps(anchor), "$anchor")
            assertTrue(card.x >= 0f && card.x + card.width <= 1600f, "$anchor")
            assertTrue(card.y >= 0f && card.y + card.height <= 900f, "$anchor")
        }
    }

    @Test
    fun `a building filling the screen leaves no place`() {
        assertNull(CardPlacement.place(Rectangle(100f, 100f, 1400f, 700f), 360f, 300f, 1600f, 900f))
        assertEquals(360f, MapCardLayout.WIDTH)
    }
}
