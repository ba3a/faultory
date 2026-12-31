package com.faultory.core.screens.menu

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.utils.Align
import com.faultory.core.config.GameConfig
import com.faultory.core.graphics.InterfaceActionResolver
import com.faultory.core.screens.worldview.InterfaceRenderContext
import com.faultory.core.screens.worldview.RenderLayer
import com.faultory.core.theme.UiSlot

/** The open page of [menu] over a dimmed screen. */
class MenuLayer(private val menu: GameMenu) : RenderLayer<InterfaceRenderContext> {
    private var page: MenuPage? = null
    private var layout: MenuLayout? = null

    override fun prepare(ctx: InterfaceRenderContext) {
        page = menu.page
        layout = menu.layout()
    }

    override fun drawFill(ctx: InterfaceRenderContext) {
        val shown = layout ?: return
        ctx.shapeRenderer.color = ctx.colors { gameMenu.overlay }
        ctx.shapeRenderer.rect(0f, 0f, GameConfig.virtualWidth, GameConfig.virtualHeight)
        ctx.box(UiSlot.PANEL, shown.panel, ctx.colors { gameMenu.background })
        shown.items.forEachIndexed { index, area ->
            val isSelected = index == menu.selectedIndex
            ctx.box(
                UiSlot.BUTTON,
                area,
                ctx.colors { if (isSelected) gameMenu.itemSelected else gameMenu.item },
                InterfaceActionResolver.actionFor(isHovered = isSelected),
                if (isSelected) ctx.colors { accents.highlight } else null
            )
        }
    }

    private fun InterfaceRenderContext.box(
        slot: UiSlot,
        area: Rectangle,
        fill: Color,
        action: String = InterfaceActionResolver.actionFor(),
        mark: Color? = null
    ) {
        art.box(artPen, slot, area, action, mark) {
            shapeRenderer.color = fill
            shapeRenderer.rect(area.x, area.y, area.width, area.height)
        }
    }

    override fun drawLine(ctx: InterfaceRenderContext) {
        val shown = layout ?: return
        ctx.art.outline(UiSlot.PANEL) {
            ctx.shapeRenderer.color = ctx.colors { gameMenu.border }
            ctx.shapeRenderer.rect(shown.panel.x, shown.panel.y, shown.panel.width, shown.panel.height)
        }
        shown.items.forEachIndexed { index, area ->
            val isSelected = index == menu.selectedIndex
            ctx.art.outline(UiSlot.BUTTON, InterfaceActionResolver.actionFor(isHovered = isSelected)) {
                ctx.shapeRenderer.color = ctx.colors { if (isSelected) accents.highlight else gameMenu.itemBorder }
                ctx.shapeRenderer.rect(area.x, area.y, area.width, area.height)
            }
        }
    }

    override fun drawText(ctx: InterfaceRenderContext) {
        val shown = layout ?: return
        val items = page?.items ?: return
        ctx.font.color = ctx.colors { gameMenu.titleText }
        ctx.write(page?.title?.invoke().orEmpty(), shown.panel.x, shown.titleTop, shown.panel.width, Align.center)

        for (placed in shown.lines) {
            val detail = placed.line.detail
            ctx.font.color = ctx.colors { if (detail == null) gameMenu.bodyText else accents.highlightText }
            val width = if (detail == null) placed.width else MenuLayout.KEY_COLUMN_WIDTH
            ctx.write(placed.line.text, placed.x, placed.top, width)
            if (detail != null) {
                ctx.font.color = ctx.colors { gameMenu.bodyText }
                ctx.write(detail, placed.detailX, placed.top, placed.detailWidth)
            }
        }

        shown.items.forEachIndexed { index, area ->
            val item = items[index]
            val value = item.value?.invoke()
            val isSelected = index == menu.selectedIndex
            val x = area.x + MenuLayout.ITEM_PADDING
            val top = area.y + (area.height + ctx.font.capHeight) / 2f
            val width = area.width - 2 * MenuLayout.ITEM_PADDING
            ctx.font.color = ctx.colors { if (isSelected) accents.highlightText else gameMenu.itemText }
            ctx.write(item.label(), x, top, width, if (value == null) Align.center else Align.left)
            if (value != null) {
                ctx.write(if (isSelected && item.steps) "< $value >" else value, x, top, width, Align.right)
            }
        }
    }

    private fun InterfaceRenderContext.write(
        text: String,
        x: Float,
        top: Float,
        width: Float,
        align: Int = Align.left
    ) {
        font.draw(spriteBatch, text, x, top, width, align, true)
    }
}
