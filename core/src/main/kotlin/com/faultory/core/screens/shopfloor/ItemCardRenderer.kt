package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.utils.Align

/** Draws [ItemCardOverlay.layout] in the chrome view. */
class ItemCardRenderer(private val overlay: ItemCardOverlay) : ShopFloorLayer {
    override fun drawFill(ctx: ShopFloorRenderContext) {
        val box = overlay.layout?.box ?: return
        ctx.shapeRenderer.color = BOX_FILL
        ctx.shapeRenderer.rect(box.x, box.y, box.width, box.height)
    }

    override fun drawLine(ctx: ShopFloorRenderContext) {
        val box = overlay.layout?.box ?: return
        ctx.shapeRenderer.color = BOX_BORDER
        ctx.shapeRenderer.rect(box.x, box.y, box.width, box.height)
    }

    override fun drawText(ctx: ShopFloorRenderContext) {
        val layout = overlay.layout ?: return
        for (row in layout.rows) {
            ctx.font.color = colorOf(row.line.style)
            ctx.hintLayout.setText(ctx.font, row.line.text, ctx.font.color, row.width, Align.left, true)
            ctx.font.draw(ctx.spriteBatch, ctx.hintLayout, row.x, row.top)
        }
    }

    private fun colorOf(style: ItemCardStyle): Color = when (style) {
        ItemCardStyle.TITLE, ItemCardStyle.PRICE -> ShopFloorPalette.TEXT_HIGHLIGHT_GOLD
        ItemCardStyle.PURPOSE, ItemCardStyle.BODY -> BODY_TEXT
        ItemCardStyle.HEADING -> HEADING_TEXT
        ItemCardStyle.DIMMED -> DIMMED_TEXT
        ItemCardStyle.FLAVOUR -> FLAVOUR_TEXT
    }

    private companion object {
        val BOX_FILL = Color(0.13f, 0.16f, 0.20f, 1f)
        val BOX_BORDER = Color(0.55f, 0.61f, 0.66f, 1f)
        val BODY_TEXT = Color(0.92f, 0.95f, 0.97f, 1f)
        val HEADING_TEXT = Color(0.21f, 0.69f, 0.82f, 1f)
        val DIMMED_TEXT = Color(0.52f, 0.56f, 0.60f, 1f)
        val FLAVOUR_TEXT = Color(0.74f, 0.69f, 0.55f, 1f)
    }
}
