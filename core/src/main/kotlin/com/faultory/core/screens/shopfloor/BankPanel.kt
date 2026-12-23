package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.config.UiMetrics
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.PurchaseOffer
import com.faultory.core.content.PurchaseOfferResolver
import com.faultory.core.content.WorkerProfile
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.ShopFloor

class BankPanel(private val catalogLookup: CatalogLookup) {
    private val mutableEntries = mutableListOf<BankEntry>()
    val entries: List<BankEntry> get() = mutableEntries

    var selectedKey: PurchaseOffer? = null
        private set
    var hoveredKey: PurchaseOffer? = null
        private set

    val autoAssignBounds = Rectangle(
        WORKER_SECTION_X + UiMetrics.bankWorkerSectionWidth + UiMetrics.bankSectionGap,
        UiMetrics.bankSectionPaddingY,
        UiMetrics.bankWorkerButtonSlotWidth,
        UiMetrics.bankCardHeight
    )
    var isAutoAssignHovered = false
        private set

    /** Units bought at least once; every other card is new. */
    var usedUnitIds: Set<String> = emptySet()

    fun markUsed(catalogId: String) {
        usedUnitIds = usedUnitIds + catalogId
    }

    fun isNew(key: PurchaseOffer): Boolean = key.catalogId !in usedUnitIds

    fun rebuild(level: LevelDefinition, ctx: EvaluationContext) {
        mutableEntries.clear()
        val offers = PurchaseOfferResolver.offersFor(
            level = level,
            workerProfilesById = catalogLookup.workerProfilesById,
            machineSpecsById = catalogLookup.machineSpecsById,
            evaluationContext = ctx
        )
        for (offer in offers) {
            mutableEntries += BankEntry(key = offer)
        }
    }

    fun layout() {
        val workerEntries = mutableEntries.filter { it.key.kind == PlacedShopObjectKind.WORKER }
        val machineEntries = mutableEntries.filter { it.key.kind == PlacedShopObjectKind.MACHINE }
        layoutSection(workerEntries, WORKER_SECTION_X, UiMetrics.bankWorkerSectionWidth)
        layoutSection(
            machineEntries,
            MACHINE_SECTION_X,
            GameConfig.virtualWidth - UiMetrics.bankSectionPaddingX - MACHINE_SECTION_X
        )
    }

    fun toggleSelect(key: PurchaseOffer) {
        selectedKey = if (selectedKey == key) null else key
    }

    fun clearSelection() {
        selectedKey = null
    }

    fun clearHover() {
        hoveredKey = null
        isAutoAssignHovered = false
    }

    fun updateHover(uiX: Float, uiY: Float, enabled: Boolean) {
        isAutoAssignHovered = enabled && autoAssignBounds.contains(uiX, uiY)
        hoveredKey = if (enabled) {
            mutableEntries.firstOrNull { it.bounds.contains(uiX, uiY) }?.key
        } else {
            null
        }
    }

    fun selectedEntry(): BankEntry? = mutableEntries.firstOrNull { it.key == selectedKey }

    private fun layoutSection(entries: List<BankEntry>, startX: Float, sectionWidth: Float) {
        if (entries.isEmpty()) return
        val gaps = (entries.size - 1) * UiMetrics.bankCardGap
        val cardWidth = minOf(UiMetrics.bankCardWidth, (sectionWidth - gaps) / entries.size)
        var currentX = startX
        for (entry in entries) {
            entry.bounds.set(currentX, UiMetrics.bankSectionPaddingY, cardWidth, UiMetrics.bankCardHeight)
            currentX += cardWidth + UiMetrics.bankCardGap
        }
    }

    companion object {
        const val WORKER_SECTION_X = UiMetrics.bankSectionPaddingX
        const val MACHINE_SECTION_X = WORKER_SECTION_X + UiMetrics.bankWorkerSectionWidth +
            UiMetrics.bankSectionGap + UiMetrics.bankWorkerButtonSlotWidth + UiMetrics.bankSectionGap
    }
}

data class BankEntry(
    val key: PurchaseOffer,
    val bounds: Rectangle = Rectangle()
)

/** The price a bank card shows; an unaffordable card is drawn dimmed. */
data class BankCardPrice(val price: Int, val affordable: Boolean)

fun bankCardPrice(
    entry: BankEntry,
    shopFloor: ShopFloor,
    workerProfilesById: Map<String, WorkerProfile>
): BankCardPrice {
    val price = requireNotNull(
        shopFloor.purchaseCost(entry.key.kind, entry.key.catalogId, workerProfilesById)
    ) { "No price for offered '${entry.key.catalogId}'" }
    return BankCardPrice(price = price, affordable = price <= shopFloor.cash)
}
