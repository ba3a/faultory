package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.utils.Align
import com.faultory.core.config.GameConfig
import com.faultory.core.config.UiMetrics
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
        renderer.color = BANK_BAND
        renderer.rect(0f, 0f, GameConfig.virtualWidth, GameConfig.bankHeight)

        for (entry in bankPanel.entries) {
            renderer.color = when {
                entry.key == bankPanel.selectedKey -> CARD_FILL_SELECTED
                entry.key == bankPanel.hoveredKey -> CARD_FILL_HOVERED
                else -> CARD_FILL_DEFAULT
            }
            renderer.rect(entry.bounds.x, entry.bounds.y, entry.bounds.width, entry.bounds.height)

            renderer.color = if (entry.key.kind == PlacedShopObjectKind.WORKER) {
                CARD_BAND_WORKER
            } else {
                CARD_BAND_MACHINE
            }
            renderer.rect(entry.bounds.x, entry.bounds.y + entry.bounds.height - 10f, entry.bounds.width, 10f)
        }
        drawBadgeFills(ctx)

        renderer.color = if (bankPanel.isAutoAssignHovered && shopFloor.hasIdleWorker()) {
            CARD_FILL_HOVERED
        } else {
            CARD_FILL_DEFAULT
        }
        val button = bankPanel.autoAssignBounds
        renderer.rect(button.x, button.y, button.width, button.height)
    }

    override fun drawLine(ctx: ShopFloorRenderContext) {
        val renderer = ctx.shapeRenderer
        for (entry in bankPanel.entries) {
            renderer.color = if (entry.key == bankPanel.selectedKey) {
                ShopFloorPalette.HIGHLIGHT_GOLD
            } else {
                CARD_BORDER_DEFAULT
            }
            renderer.rect(entry.bounds.x, entry.bounds.y, entry.bounds.width, entry.bounds.height)
        }
        renderer.color = CARD_BORDER_DEFAULT
        val button = bankPanel.autoAssignBounds
        renderer.rect(button.x, button.y, button.width, button.height)
    }

    override fun drawText(ctx: ShopFloorRenderContext) {
        val batch = ctx.spriteBatch
        val font = ctx.font
        val titleLayout = ctx.titleLayout
        val hintLayout = ctx.hintLayout

        font.color = HEADER_TEXT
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

            font.color = if (affordable) ENTRY_TITLE_TEXT else ENTRY_DIMMED_TEXT
            titleLayout.setText(
                font, Messages.catalog(nameKey, entry.key.catalogId), font.color, textWidth, Align.left, true
            )
            font.draw(batch, titleLayout, textX, entry.bounds.y + entry.bounds.height - TITLE_TOP_INSET)

            font.color = if (affordable) ENTRY_HINT_TEXT else ENTRY_DIMMED_TEXT
            hintLayout.setText(font, Messages.text(kindKey))
            font.draw(batch, hintLayout, textX, entry.bounds.y + KIND_BASELINE)

            font.color = if (affordable) ShopFloorPalette.TEXT_HIGHLIGHT_GOLD else ENTRY_DIMMED_TEXT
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
        ctx.shapeRenderer.color = BADGE_FILL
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
        ctx.font.color = BADGE_TEXT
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
        font.color = if (shopFloor.hasIdleWorker()) ENTRY_TITLE_TEXT else ENTRY_DIMMED_TEXT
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
        private val BADGE_FILL = Color(0.96f, 0.84f, 0.48f, 1f)
        private val BADGE_TEXT = Color(0.10f, 0.11f, 0.14f, 1f)
        private val BANK_BAND = Color(0.10f, 0.11f, 0.14f, 1f)
        private val CARD_FILL_SELECTED = Color(0.31f, 0.56f, 0.63f, 1f)
        private val CARD_FILL_HOVERED = Color(0.24f, 0.29f, 0.34f, 1f)
        private val CARD_FILL_DEFAULT = Color(0.18f, 0.21f, 0.25f, 1f)
        private val CARD_BAND_WORKER = Color(0.21f, 0.69f, 0.82f, 1f)
        private val CARD_BAND_MACHINE = Color(0.75f, 0.53f, 0.22f, 1f)
        private val CARD_BORDER_DEFAULT = Color(0.44f, 0.49f, 0.54f, 1f)
        private val HEADER_TEXT = Color(0.93f, 0.95f, 0.97f, 1f)
        private val ENTRY_TITLE_TEXT = Color(0.95f, 0.96f, 0.97f, 1f)
        private val ENTRY_HINT_TEXT = Color(0.74f, 0.79f, 0.84f, 1f)
        private val ENTRY_DIMMED_TEXT = Color(0.45f, 0.48f, 0.52f, 1f)
    }
}
