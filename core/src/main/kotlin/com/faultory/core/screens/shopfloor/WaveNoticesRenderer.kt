package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.utils.Align
import com.faultory.core.config.UiMetrics
import com.faultory.core.theme.UiSlot

/** Draws the wave list and the wave banner in the chrome view. */
class WaveNoticesRenderer(private val notices: WaveNotices) : ShopFloorLayer {
    private var list: WavePanel? = null
    private var banner: WavePanel? = null

    override fun prepare(ctx: ShopFloorRenderContext) {
        list = notices.list()
        banner = notices.banner()
    }

    override fun drawFill(ctx: ShopFloorRenderContext) {
        list?.let { fill(ctx, it, ctx.colors { waves.list }) }
        banner?.let { fill(ctx, it, ctx.colors { waves.banner }) }
    }

    override fun drawLine(ctx: ShopFloorRenderContext) {
        list?.let { outline(ctx, it, ctx.colors { waves.listBorder }) }
        banner?.let { outline(ctx, it, ctx.colors { waves.bannerBorder }) }
    }

    override fun drawText(ctx: ShopFloorRenderContext) {
        list?.let { panel ->
            write(ctx, panel, Align.left) { row -> ctx.colors { if (row.isTitle) waves.titleText else waves.bodyText } }
        }
        banner?.let { panel -> write(ctx, panel, Align.center) { ctx.colors { waves.bannerText } } }
        ctx.font.color = Color.WHITE
    }

    private fun fill(ctx: ShopFloorRenderContext, panel: WavePanel, color: Color) {
        val box = panel.box
        ctx.art.box(ctx.artPen, UiSlot.PANEL, box) {
            ctx.shapeRenderer.color = color
            ctx.shapeRenderer.rect(box.x, box.y, box.width, box.height)
        }
    }

    private fun outline(ctx: ShopFloorRenderContext, panel: WavePanel, color: Color) {
        val box = panel.box
        ctx.art.outline(UiSlot.PANEL) {
            ctx.shapeRenderer.color = color
            ctx.shapeRenderer.rect(box.x, box.y, box.width, box.height)
        }
    }

    private fun write(ctx: ShopFloorRenderContext, panel: WavePanel, align: Int, colorOf: (WavePanelRow) -> Color) {
        for (row in panel.rows) {
            ctx.font.color = colorOf(row)
            ctx.hintLayout.setText(ctx.font, row.text, ctx.font.color, panel.textWidth, align, true)
            ctx.font.draw(ctx.spriteBatch, ctx.hintLayout, panel.box.x + UiMetrics.wavePanelPadding, row.top)
        }
    }
}
