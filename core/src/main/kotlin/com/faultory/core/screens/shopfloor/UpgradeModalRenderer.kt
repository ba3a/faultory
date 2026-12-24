package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.graphics.InterfaceActionResolver
import com.faultory.core.theme.UiSlot
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.ShopFloor

class UpgradeModalRenderer(
    private val upgradeFlow: UpgradeFlowController,
    private val shopFloor: ShopFloor
) : ShopFloorLayer {
    override fun drawFill(ctx: ShopFloorRenderContext) {
        val modal = upgradeFlow.modal ?: return
        val renderer = ctx.shapeRenderer

        renderer.color = ctx.colors { upgrade.overlay }
        renderer.rect(0f, 0f, GameConfig.virtualWidth, GameConfig.virtualHeight)

        ctx.art.box(ctx.artPen, UiSlot.PANEL, modal.bounds) {
            renderer.color = ctx.colors { upgrade.background }
            renderer.rect(modal.bounds.x, modal.bounds.y, modal.bounds.width, modal.bounds.height)
        }

        modal.options.forEachIndexed { index, option ->
            val affordable = shopFloor.cash >= option.cost
            val stateColor = when {
                index != upgradeFlow.hoveredOptionIndex -> null
                affordable -> ctx.colors { upgrade.optionHovered }
                else -> ctx.colors { upgrade.optionUnaffordable }
            }
            ctx.art.box(ctx.artPen, UiSlot.CARD, option.bounds, actionFor(index, option), stateColor) {
                renderer.color = stateColor ?: ctx.colors { upgrade.option }
                renderer.rect(option.bounds.x, option.bounds.y, option.bounds.width, option.bounds.height)
            }

            renderer.color = when (option.kind) {
                PlacedShopObjectKind.WORKER -> ctx.colors { upgrade.workerStripe }
                PlacedShopObjectKind.MACHINE -> ctx.colors { upgrade.machineStripe }
            }
            renderer.rect(option.bounds.x, option.bounds.y + option.bounds.height - 10f, option.bounds.width, 10f)
        }
    }

    override fun drawLine(ctx: ShopFloorRenderContext) {
        val modal = upgradeFlow.modal ?: return
        val renderer = ctx.shapeRenderer
        ctx.art.outline(UiSlot.PANEL) {
            renderer.color = ctx.colors { upgrade.border }
            renderer.rect(modal.bounds.x, modal.bounds.y, modal.bounds.width, modal.bounds.height)
        }

        modal.options.forEachIndexed { index, option ->
            ctx.art.outline(UiSlot.CARD, actionFor(index, option)) {
                renderer.color = ctx.colors {
                    if (index == upgradeFlow.hoveredOptionIndex) accents.highlight else upgrade.optionBorder
                }
                renderer.rect(option.bounds.x, option.bounds.y, option.bounds.width, option.bounds.height)
            }
        }
    }

    private fun actionFor(index: Int, option: LaidOutUpgradeOption): String = InterfaceActionResolver.actionFor(
        isAvailable = shopFloor.cash >= option.cost,
        isHovered = index == upgradeFlow.hoveredOptionIndex
    )

    override fun drawText(ctx: ShopFloorRenderContext) {
        val modal = upgradeFlow.modal ?: return
        val batch = ctx.spriteBatch
        val font = ctx.font
        val titleLayout = ctx.titleLayout
        val hintLayout = ctx.hintLayout

        font.color = ctx.colors { upgrade.titleText }
        titleLayout.setText(font, Messages.text(UiMessageKey.UPGRADE_TITLE))
        font.draw(batch, titleLayout, modal.bounds.x + (modal.bounds.width - titleLayout.width) / 2f, modal.bounds.y + modal.bounds.height - 22f)

        for (option in modal.options) {
            val affordable = shopFloor.cash >= option.cost
            val (nameKey, kindKey) = when (option.kind) {
                PlacedShopObjectKind.WORKER -> CatalogMessageKey.WORKER_DISPLAYNAME to UiMessageKey.UPGRADE_WORKER
                PlacedShopObjectKind.MACHINE -> CatalogMessageKey.MACHINE_DISPLAYNAME to UiMessageKey.UPGRADE_MACHINE
            }
            font.color = ctx.colors { upgrade.optionTitleText }
            titleLayout.setText(font, Messages.catalog(nameKey, option.targetCatalogId))
            font.draw(batch, titleLayout, option.bounds.x + 12f, option.bounds.y + option.bounds.height - 20f)

            font.color = ctx.colors { upgrade.optionHintText }
            hintLayout.setText(font, Messages.text(kindKey))
            font.draw(batch, hintLayout, option.bounds.x + 12f, option.bounds.y + 48f)

            font.color = ctx.colors { if (affordable) accents.highlightText else upgrade.unaffordableText }
            hintLayout.setText(font, Messages.format(UiMessageKey.UPGRADE_COST, option.cost))
            font.draw(batch, hintLayout, option.bounds.x + 12f, option.bounds.y + 24f)
        }
    }
}
