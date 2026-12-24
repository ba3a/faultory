package com.faultory.core.screens.shopfloor

class ObjectContextMenuRenderer(
    private val workerAssignment: WorkerAssignmentController
) : ShopFloorLayer {
    override fun drawFill(ctx: ShopFloorRenderContext) {
        val contextMenu = workerAssignment.contextMenu ?: return
        val renderer = ctx.shapeRenderer
        renderer.color = ctx.colors { menu.background }
        renderer.rect(contextMenu.bounds.x, contextMenu.bounds.y, contextMenu.bounds.width, contextMenu.bounds.height)
        for (option in contextMenu.options) {
            renderer.color = ctx.colors {
                if (workerAssignment.hoveredContextAction == option.action) menu.optionHovered else menu.option
            }
            renderer.rect(option.bounds.x, option.bounds.y, option.bounds.width, option.bounds.height)
        }
    }

    override fun drawLine(ctx: ShopFloorRenderContext) {
        val contextMenu = workerAssignment.contextMenu ?: return
        val renderer = ctx.shapeRenderer
        renderer.color = ctx.colors { menu.border }
        renderer.rect(contextMenu.bounds.x, contextMenu.bounds.y, contextMenu.bounds.width, contextMenu.bounds.height)
        for (option in contextMenu.options) {
            renderer.color = ctx.colors {
                if (workerAssignment.hoveredContextAction == option.action) accents.highlight else menu.optionBorder
            }
            renderer.rect(option.bounds.x, option.bounds.y, option.bounds.width, option.bounds.height)
        }
    }

    override fun drawText(ctx: ShopFloorRenderContext) {
        val contextMenu = workerAssignment.contextMenu ?: return
        val batch = ctx.spriteBatch
        val font = ctx.font
        val titleLayout = ctx.titleLayout
        for (option in contextMenu.options) {
            font.color = ctx.colors {
                if (workerAssignment.hoveredContextAction == option.action) accents.highlightText else menu.optionText
            }
            titleLayout.setText(font, workerAssignment.labelFor(contextMenu.objectId, option.action))
            font.draw(batch, titleLayout, option.bounds.x + 12f, option.bounds.y + option.bounds.height - 12f)
        }
    }
}
