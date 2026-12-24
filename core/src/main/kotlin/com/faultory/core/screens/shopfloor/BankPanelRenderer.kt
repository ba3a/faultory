package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.utils.Align
import com.faultory.core.config.GameConfig
import com.faultory.core.config.UiMetrics
import com.faultory.core.graphics.InterfaceActionResolver
import com.faultory.core.theme.UiSlot
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.screens.worldview.AllVisible
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.ShopFloor

class BankPanelRenderer(
    private val bankPanel: BankPanel,
    private val shopFloor: ShopFloor,
    private val catalogLookup: CatalogLookup,
    private val chromeVisibility: ChromeVisibility = AllVisible
) : ShopFloorLayer {
    override fun drawFill(ctx: ShopFloorRenderContext) {
        val renderer = ctx.shapeRenderer
        val band = Rectangle(0f, 0f, GameConfig.virtualWidth, GameConfig.bankHeight)
        ctx.art.box(ctx.artPen, UiSlot.PANEL, band) {
            renderer.color = ctx.colors { bank.band }
            renderer.rect(band.x, band.y, band.width, band.height)
        }

        for (entry in bankPanel.entries) {
            val mark = when (entry.key) {
                bankPanel.selectedKey -> ctx.colors { accents.highlight }
                bankPanel.hoveredKey -> ctx.colors { bank.cardHovered }
                else -> null
            }
            ctx.art.box(ctx.artPen, UiSlot.CARD, entry.bounds, actionFor(entry), mark) {
                renderer.color = when {
                    entry.key == bankPanel.selectedKey -> ctx.colors { bank.cardSelected }
                    entry.key == bankPanel.hoveredKey -> ctx.colors { bank.cardHovered }
                    else -> ctx.colors { bank.card }
                }
                renderer.rect(entry.bounds.x, entry.bounds.y, entry.bounds.width, entry.bounds.height)
            }

            renderer.color = if (entry.key.kind == PlacedShopObjectKind.WORKER) {
                ctx.colors { bank.workerStripe }
            } else {
                ctx.colors { bank.machineStripe }
            }
            renderer.rect(entry.bounds.x, entry.bounds.y + entry.bounds.height - 10f, entry.bounds.width, 10f)
        }
        drawBadgeFills(ctx)

        val button = bankPanel.autoAssignBounds
        val isHighlighted = bankPanel.isAutoAssignHovered && shopFloor.hasIdleWorker()
        val mark = if (isHighlighted) ctx.colors { bank.cardHovered } else null
        ctx.art.box(ctx.artPen, UiSlot.BUTTON, button, autoAssignAction(), mark) {
            renderer.color = if (isHighlighted) ctx.colors { bank.cardHovered } else ctx.colors { bank.card }
            renderer.rect(button.x, button.y, button.width, button.height)
        }
    }

    private fun actionFor(entry: BankEntry): String = InterfaceActionResolver.actionFor(
        isAvailable = bankCardPrice(entry, shopFloor, catalogLookup.workerProfilesById).affordable,
        isHovered = entry.key == bankPanel.hoveredKey
    )

    private fun autoAssignAction(): String = InterfaceActionResolver.actionFor(
        isAvailable = shopFloor.hasIdleWorker(),
        isHovered = bankPanel.isAutoAssignHovered
    )

    override fun drawLine(ctx: ShopFloorRenderContext) {
        val renderer = ctx.shapeRenderer
        for (entry in bankPanel.entries) {
            ctx.art.outline(UiSlot.CARD, actionFor(entry)) {
                renderer.color = if (entry.key == bankPanel.selectedKey) {
                    ctx.colors { accents.highlight }
                } else {
                    ctx.colors { bank.cardBorder }
                }
                renderer.rect(entry.bounds.x, entry.bounds.y, entry.bounds.width, entry.bounds.height)
            }
        }
        ctx.art.outline(UiSlot.BUTTON, autoAssignAction()) {
            renderer.color = ctx.colors { bank.cardBorder }
            val button = bankPanel.autoAssignBounds
            renderer.rect(button.x, button.y, button.width, button.height)
        }
    }

    override fun drawText(ctx: ShopFloorRenderContext) {
        val batch = ctx.spriteBatch
        val font = ctx.font
        val titleLayout = ctx.titleLayout
        val hintLayout = ctx.hintLayout

        font.color = ctx.colors { bank.headerText }
        titleLayout.setText(font, Messages.text(UiMessageKey.BANK_WORKERS))
        font.draw(batch, titleLayout, BankPanel.WORKER_SECTION_X, GameConfig.bankHeight - 18f)

        titleLayout.setText(font, Messages.text(UiMessageKey.BANK_MACHINES))
        font.draw(batch, titleLayout, BankPanel.MACHINE_SECTION_X, GameConfig.bankHeight - 18f)

        for (entry in bankPanel.entries) {
            val (nameKey, kindKey) = when (entry.key.kind) {
                PlacedShopObjectKind.WORKER -> CatalogMessageKey.WORKER_DISPLAYNAME to UiMessageKey.BANK_WORKER
                PlacedShopObjectKind.MACHINE -> CatalogMessageKey.MACHINE_DISPLAYNAME to UiMessageKey.BANK_MACHINE
            }
            val (price, affordable) = bankCardPrice(entry, shopFloor, catalogLookup.workerProfilesById)
            val textX = entry.bounds.x + UiMetrics.bankCardTextInset
            val textWidth = entry.bounds.width - 2 * UiMetrics.bankCardTextInset

            font.color = ctx.colors { if (affordable) bank.titleText else bank.dimmedText }
            titleLayout.setText(
                font, Messages.catalog(nameKey, entry.key.catalogId), font.color, textWidth, Align.left, true
            )
            font.draw(batch, titleLayout, textX, entry.bounds.y + entry.bounds.height - TITLE_TOP_INSET)

            font.color = ctx.colors { if (affordable) bank.hintText else bank.dimmedText }
            hintLayout.setText(font, Messages.text(kindKey))
            font.draw(batch, hintLayout, textX, entry.bounds.y + KIND_BASELINE)

            font.color = ctx.colors { if (affordable) accents.highlightText else bank.dimmedText }
            hintLayout.setText(font, Messages.format(UiMessageKey.BANK_PRICE, price))
            font.draw(batch, hintLayout, textX, entry.bounds.y + PRICE_BASELINE)
        }

        drawBadgeLabels(ctx)
        drawAutoAssignLabel(ctx)
    }

    private fun newEntries(): List<BankEntry> =
        if (chromeVisibility.isVisible(ChromeElement.NEW_BADGES)) {
            bankPanel.entries.filter { bankPanel.isNew(it.key) }
        } else {
            emptyList()
        }

    /** A tag in the card's bottom-right corner, clear of the name and the price. */
    private fun drawBadgeFills(ctx: ShopFloorRenderContext) {
        ctx.hintLayout.setText(ctx.font, Messages.text(UiMessageKey.BANK_NEW))
        val width = ctx.hintLayout.width + 2 * BADGE_PADDING
        ctx.shapeRenderer.color = ctx.colors { bank.badge }
        for (entry in newEntries()) {
            ctx.shapeRenderer.rect(
                entry.bounds.x + entry.bounds.width - width - BADGE_INSET,
                entry.bounds.y + BADGE_INSET,
                width,
                BADGE_HEIGHT
            )
        }
    }

    private fun drawBadgeLabels(ctx: ShopFloorRenderContext) {
        ctx.font.color = ctx.colors { bank.badgeText }
        ctx.hintLayout.setText(ctx.font, Messages.text(UiMessageKey.BANK_NEW))
        val width = ctx.hintLayout.width + 2 * BADGE_PADDING
        for (entry in newEntries()) {
            ctx.font.draw(
                ctx.spriteBatch,
                ctx.hintLayout,
                entry.bounds.x + entry.bounds.width - width - BADGE_INSET + BADGE_PADDING,
                entry.bounds.y + BADGE_INSET + (BADGE_HEIGHT + ctx.hintLayout.height) / 2f
            )
        }
    }

    private fun drawAutoAssignLabel(ctx: ShopFloorRenderContext) {
        val button = bankPanel.autoAssignBounds
        val font = ctx.font
        val layout = ctx.titleLayout
        font.color = ctx.colors { if (shopFloor.hasIdleWorker()) bank.titleText else bank.dimmedText }
        layout.setText(
            font,
            Messages.text(UiMessageKey.BANK_AUTO_ASSIGN),
            font.color,
            button.width - 2 * UiMetrics.bankCardTextInset,
            Align.center,
            true
        )
        font.draw(
            ctx.spriteBatch,
            layout,
            button.x + UiMetrics.bankCardTextInset,
            button.y + (button.height + layout.height) / 2f
        )
    }

    private companion object {
        private const val TITLE_TOP_INSET = 16f
        private const val KIND_BASELINE = 40f
        private const val PRICE_BASELINE = 20f
        private const val BADGE_PADDING = 4f
        private const val BADGE_INSET = 4f
        private const val BADGE_HEIGHT = 18f
    }
}
