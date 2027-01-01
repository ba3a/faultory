package com.faultory.core.screens.shopfloor

import com.faultory.core.graphics.InterfaceActionResolver
import com.faultory.core.theme.UiSlot

class ObjectContextMenuRenderer(
    private val workerAssignment: WorkerAssignmentController
) : ShopFloorLayer {
    override fun drawFill(ctx: ShopFloorRenderContext) {
        val contextMenu = workerAssignment.contextMenu ?: return
        val renderer = ctx.shapeRenderer
        val bounds = contextMenu.bounds
        ctx.art.box(ctx.artPen, UiSlot.PANEL, bounds) {
            renderer.color = ctx.colors { menu.background }
            renderer.rect(bounds.x, bounds.y, bounds.width, bounds.height)
        }
        for (option in contextMenu.options) {
            val isHovered = workerAssignment.hoveredOption == option
            val mark = if (isHovered) ctx.colors { accents.highlight } else null
            ctx.art.box(ctx.artPen, UiSlot.MENU_ROW, option.bounds, actionFor(option), mark) {
                renderer.color = ctx.colors { if (isHovered) menu.optionHovered else menu.option }
                renderer.rect(option.bounds.x, option.bounds.y, option.bounds.width, option.bounds.height)
            }
        }
    }

    private fun actionFor(option: ObjectContextMenuOption): String = InterfaceActionResolver.actionFor(
        isAvailable = workerAssignment.isAffordable(option),
        isHovered = workerAssignment.hoveredOption == option
    )

    override fun drawLine(ctx: ShopFloorRenderContext) {
        val contextMenu = workerAssignment.contextMenu ?: return
        val renderer = ctx.shapeRenderer
        val bounds = contextMenu.bounds
        ctx.art.outline(UiSlot.PANEL) {
            renderer.color = ctx.colors { menu.border }
            renderer.rect(bounds.x, bounds.y, bounds.width, bounds.height)
        }
        for (option in contextMenu.options) {
            ctx.art.outline(UiSlot.MENU_ROW, actionFor(option)) {
                renderer.color = ctx.colors {
                    if (workerAssignment.hoveredOption == option) accents.highlight else menu.optionBorder
                }
                renderer.rect(option.bounds.x, option.bounds.y, option.bounds.width, option.bounds.height)
            }
        }
    }

    override fun drawText(ctx: ShopFloorRenderContext) {
        val contextMenu = workerAssignment.contextMenu ?: return
        val batch = ctx.spriteBatch
        val font = ctx.font
        val titleLayout = ctx.titleLayout
        for (option in contextMenu.options) {
            font.color = ctx.colors {
                when {
                    !workerAssignment.isAffordable(option) -> menu.dimmedText
                    workerAssignment.hoveredOption == option -> accents.highlightText
                    else -> menu.optionText
                }
            }
            titleLayout.setText(font, workerAssignment.labelFor(contextMenu.objectId, option))
            font.draw(batch, titleLayout, option.bounds.x + 12f, option.bounds.y + option.bounds.height - 12f)
        }
    }
}
