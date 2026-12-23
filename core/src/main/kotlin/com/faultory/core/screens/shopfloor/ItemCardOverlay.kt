package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.config.UiMetrics
import com.faultory.core.content.PurchaseOffer
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility

/** One paragraph in its place: [x] and [top] are its top-left corner, wrapped at [width]. */
data class ItemCardRow(val line: ItemCardLine, val x: Float, val top: Float, val width: Float)

data class ItemCardLayout(val box: Rectangle, val rows: List<ItemCardRow>) {
    companion object {
        /** Above the bank, centred on the card [anchor] as far as the screen allows. */
        fun of(lines: List<ItemCardLine>, anchor: Rectangle, textHeight: (String, Float) -> Float): ItemCardLayout {
            val width = UiMetrics.itemCardWidth
            val padding = UiMetrics.itemCardPadding
            val widths = lines.map { width - 2 * padding - it.indent * UiMetrics.itemCardIndent }
            val gaps = lines.mapIndexed { index, line ->
                when {
                    index == 0 -> 0f
                    line.style in SECTION_STARTS -> UiMetrics.itemCardSectionGap
                    else -> UiMetrics.itemCardLineGap
                }
            }
            val heights = lines.mapIndexed { index, line -> textHeight(line.text, widths[index]) }
            val height = 2 * padding + gaps.sum() + heights.sum()

            val margin = UiMetrics.itemCardMargin
            val x = (anchor.x + (anchor.width - width) / 2f)
                .coerceIn(margin, GameConfig.virtualWidth - margin - width)
            val y = GameConfig.bankHeight + margin

            var top = y + height - padding
            val rows = lines.mapIndexed { index, line ->
                top -= gaps[index]
                ItemCardRow(line, x + padding + line.indent * UiMetrics.itemCardIndent, top, widths[index])
                    .also { top -= heights[index] }
            }
            return ItemCardLayout(Rectangle(x, y, width, height), rows)
        }

        private val SECTION_STARTS = setOf(ItemCardStyle.PURPOSE, ItemCardStyle.HEADING, ItemCardStyle.FLAVOUR)
    }
}

/**
 * The item card on screen. It opens once the pointer rests on a bank card, or pinned by a
 * right-click. The first closes when the pointer leaves that card; a pinned one stays until [close].
 * While [ChromeElement.ITEM_CARD] is hidden there is no card, so nothing waits on an unseen one.
 */
class ItemCardOverlay(
    private val bankPanel: BankPanel,
    private val visibility: ChromeVisibility,
    private val linesFor: (PurchaseOffer) -> List<ItemCardLine>,
    private val textHeight: (String, Float) -> Float
) {
    private var pinned: PurchaseOffer? = null
    private var rested: PurchaseOffer? = null
    private var restedSeconds = 0f
    private var isDismissed = false
    private var shown: Pair<PurchaseOffer, ItemCardLayout>? = null

    /** The offer whose card is open, or null. */
    val offer: PurchaseOffer?
        get() {
            if (!visibility.isVisible(ChromeElement.ITEM_CARD)) return null
            return pinned ?: rested?.takeIf {
                !isDismissed && restedSeconds >= UiMetrics.itemCardRestSeconds && it == bankPanel.hoveredKey
            }
        }

    val isPinned: Boolean get() = pinned != null && offer != null

    /** Built once per opening. */
    val layout: ItemCardLayout?
        get() {
            val open = offer
            if (open == null) {
                shown = null
                return null
            }
            shown?.takeIf { it.first == open }?.let { return it.second }
            val anchor = bankPanel.entries.firstOrNull { it.key == open }?.bounds ?: return null
            return ItemCardLayout.of(linesFor(open), anchor, textHeight).also { shown = open to it }
        }

    fun covers(uiX: Float, uiY: Float): Boolean = layout?.box?.contains(uiX, uiY) == true

    /** [deltaSeconds] is the frame's effective delta; the rest counts while paused too. */
    fun update(deltaSeconds: Float) {
        val hovered = bankPanel.hoveredKey
        if (hovered != rested) {
            rested = hovered
            restedSeconds = 0f
            isDismissed = false
        } else if (hovered != null) {
            restedSeconds += deltaSeconds
        }
    }

    /** Opens the card of [key] to stay; false when cards are not shown. */
    fun pin(key: PurchaseOffer): Boolean {
        if (!visibility.isVisible(ChromeElement.ITEM_CARD)) return false
        pinned = key
        return true
    }

    /** The card of the bank card under the pointer does not come back until the pointer leaves it. */
    fun close() {
        pinned = null
        rested = bankPanel.hoveredKey
        restedSeconds = 0f
        isDismissed = true
        shown = null
    }
}
