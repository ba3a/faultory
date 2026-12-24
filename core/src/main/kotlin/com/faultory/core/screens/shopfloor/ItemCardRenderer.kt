package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.utils.Align
import com.faultory.core.theme.UiSlot

/** Draws [ItemCardOverlay.layout] in the chrome view. */
class ItemCardRenderer(private val overlay: ItemCardOverlay) : ShopFloorLayer {
    override fun drawFill(ctx: ShopFloorRenderContext) {
        val box = overlay.layout?.box ?: return
        ctx.art.box(ctx.artPen, UiSlot.PANEL, box) {
            ctx.shapeRenderer.color = ctx.colors { itemCard.fill }
            ctx.shapeRenderer.rect(box.x, box.y, box.width, box.height)
        }
    }

    override fun drawLine(ctx: ShopFloorRenderContext) {
        val box = overlay.layout?.box ?: return
        ctx.art.outline(UiSlot.PANEL) {
            ctx.shapeRenderer.color = ctx.colors { itemCard.border }
            ctx.shapeRenderer.rect(box.x, box.y, box.width, box.height)
        }
    }

    override fun drawText(ctx: ShopFloorRenderContext) {
        val layout = overlay.layout ?: return
        for (row in layout.rows) {
            ctx.font.color = colorOf(ctx, row.line.style)
            ctx.hintLayout.setText(ctx.font, row.line.text, ctx.font.color, row.width, Align.left, true)
            ctx.font.draw(ctx.spriteBatch, ctx.hintLayout, row.x, row.top)
        }
    }

    private fun colorOf(ctx: ShopFloorRenderContext, style: ItemCardStyle): Color = when (style) {
        ItemCardStyle.TITLE, ItemCardStyle.PRICE -> ctx.colors { accents.highlightText }
        ItemCardStyle.PURPOSE, ItemCardStyle.BODY -> ctx.colors { itemCard.bodyText }
        ItemCardStyle.HEADING -> ctx.colors { itemCard.headingText }
        ItemCardStyle.DIMMED -> ctx.colors { itemCard.dimmedText }
        ItemCardStyle.FLAVOUR -> ctx.colors { itemCard.flavourText }
    }
}
