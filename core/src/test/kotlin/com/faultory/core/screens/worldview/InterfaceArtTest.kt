package com.faultory.core.screens.worldview

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.graphics.ActionClip
import com.faultory.core.graphics.ArtFrame
import com.faultory.core.graphics.ArtSource
import com.faultory.core.graphics.NinePatchPiece
import com.faultory.core.graphics.SkinArtSource
import com.faultory.core.graphics.SkinDefinition
import com.faultory.core.shop.Orientation
import com.faultory.core.theme.UiSlot
import com.faultory.core.theme.UiTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InterfaceArtTest {
    private val calls = mutableListOf<String>()

    private val pen = object : ArtPen {
        override fun draw(frame: ArtFrame, pieces: List<NinePatchPiece>, degrees: Float, tint: Color?) {
            calls += "art:${frame.action}:${pieces.size}" + if (tint != null) ":tinted" else ""
        }

        override fun frame(area: Rectangle, thickness: Float, color: Color) {
            calls += "mark"
        }
    }

    private val area = Rectangle(10f, 20f, 200f, 100f)

    /** Art with an idle and a hover frame. */
    private val source = ArtSource { _, action, _ ->
        ArtFrame(TextureRegion(), 16, 16, if (action == "hover") "hover" else "idle")
    }

    private val themed = InterfaceArt(
        UiTheme.Art(
            panel = UiTheme.NinePatch("ui_panel", UiTheme.Insets(4, 4, 4, 4)),
            meterFill = UiTheme.Stretched("ui_fill"),
            star = UiTheme.Stretched("ui_star")
        ),
        source
    )

    private fun InterfaceArt.panel(name: String, action: String = "idle", mark: Color? = null) {
        box(pen, UiSlot.PANEL, area, action, mark) { calls += "shape:$name" }
        outline(UiSlot.PANEL, action) { calls += "border:$name" }
    }

    @Test
    fun `an empty slot draws the shape and its border`() {
        InterfaceArt(source = source).panel("hud", mark = Color.WHITE)

        assertEquals(listOf("shape:hud", "border:hud"), calls)
    }

    @Test
    fun `art replaces the fill and the border`() {
        themed.panel("hud")

        assertEquals(listOf("art:idle:9"), calls)
    }

    @Test
    fun `art is drawn where the shape was, so the layers above still cover it`() {
        themed.box(pen, UiSlot.PANEL, area) { calls += "shape:hud" }
        calls += "fill:hud stripe"
        calls += "fill:modal overlay"
        themed.box(pen, UiSlot.PANEL, area) { calls += "shape:modal" }

        assertEquals(listOf("art:idle:9", "fill:hud stripe", "fill:modal overlay", "art:idle:9"), calls)
    }

    @Test
    fun `a state shown by colour is framed over the art`() {
        themed.panel("card", action = "disabled", mark = Color.WHITE)

        assertEquals(listOf("art:idle:9", "mark"), calls)
    }

    @Test
    fun `an icon is tinted only while its state borrows the idle art`() {
        themed.icon(pen, UiSlot.STAR, area, "disabled", borrowedTint = Color.WHITE) { calls += "shape" }
        themed.icon(pen, UiSlot.STAR, area, "hover", borrowedTint = Color.WHITE) { calls += "shape" }

        assertEquals(listOf("art:idle:1:tinted", "art:hover:1"), calls)
    }

    @Test
    fun `the art of a bar always takes the bar's colour`() {
        themed.fill(pen, area, Color.WHITE) { calls += "shape" }
        InterfaceArt(source = source).fill(pen, area, Color.WHITE) { calls += "shape" }

        assertEquals(listOf("art:idle:1:tinted", "shape"), calls)
    }

    @Test
    fun `art leaves the area as it was`() {
        themed.panel("hud")

        assertEquals(Rectangle(10f, 20f, 200f, 100f), area)
    }

    @Test
    fun `art missing on disk draws the shape and is reported once`() {
        val reported = mutableListOf<String>()
        val missing = SkinArtSource({ null }, { null }, reported::add)
        val art = InterfaceArt(UiTheme.Art(panel = UiTheme.NinePatch("gone")), missing)

        art.panel("hud")
        art.panel("hud")

        assertEquals(listOf("shape:hud", "border:hud", "shape:hud", "border:hud"), calls)
        assertEquals(listOf("gone"), reported)
    }

    @Test
    fun `a skin whose atlas is missing gives no frame`() {
        val definition = SkinDefinition(
            atlas = "textures/gone.atlas",
            actions = mapOf("idle" to ActionClip(mapOf(Orientation.SOUTH to listOf("idle_south"))))
        )
        val reported = mutableListOf<String>()

        assertNull(SkinArtSource({ definition }, { null }, reported::add).frame("gone", "idle", 0f))
        assertEquals(listOf("gone"), reported)
    }
}
