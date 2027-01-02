package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.config.UiMetrics
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.MachineType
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

    /** A level that offers no workers has no section for them: the machine cards take its place. */
    val hasWorkerSection: Boolean get() = mutableEntries.any { it.key.kind == PlacedShopObjectKind.WORKER }

    val machineSectionX: Float get() = if (hasWorkerSection) MACHINE_SECTION_X else WORKER_SECTION_X

    private val autoAssignSlot = Rectangle(
        WORKER_SECTION_X + UiMetrics.bankWorkerSectionWidth + UiMetrics.bankSectionGap,
        UiMetrics.bankSectionPaddingY,
        UiMetrics.bankWorkerButtonSlotWidth,
        UiMetrics.bankCardHeight
    )

    /** Null without a worker section. */
    val autoAssignBounds: Rectangle? get() = autoAssignSlot.takeIf { hasWorkerSection }
    var isAutoAssignHovered = false
        private set

    /** Units bought at least once; every other card is new. */
    var usedUnitIds: Set<String> = emptySet()

    fun markUsed(catalogId: String) {
        usedUnitIds = usedUnitIds + catalogId
    }

    fun isCounterItem(key: PurchaseOffer): Boolean =
        key.kind == PlacedShopObjectKind.MACHINE &&
            catalogLookup.machineSpecsById[key.catalogId]?.type == MachineType.FIXTURE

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
        val (counterItems, machineEntries) = mutableEntries
            .filter { it.key.kind == PlacedShopObjectKind.MACHINE }
            .partition { isCounterItem(it.key) }
        val rightEdge = GameConfig.virtualWidth - UiMetrics.bankSectionPaddingX
        layoutSection(workerEntries, cardRow(WORKER_SECTION_X, UiMetrics.bankWorkerSectionWidth))
        layoutSection(machineEntries, cardRow(machineSectionX, rightEdge - machineSectionX))
        layoutSection(
            counterItems,
            Rectangle(
                COUNTER_ITEM_SECTION_X,
                UiMetrics.bankCounterItemRowY,
                rightEdge - COUNTER_ITEM_SECTION_X,
                UiMetrics.bankCounterItemHeight
            ),
            UiMetrics.bankCounterItemWidth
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
        isAutoAssignHovered = enabled && autoAssignBounds?.contains(uiX, uiY) == true
        hoveredKey = if (enabled) {
            mutableEntries.firstOrNull { it.bounds.contains(uiX, uiY) }?.key
        } else {
            null
        }
    }

    fun selectedEntry(): BankEntry? = mutableEntries.firstOrNull { it.key == selectedKey }

    private fun cardRow(x: Float, width: Float) =
        Rectangle(x, UiMetrics.bankSectionPaddingY, width, UiMetrics.bankCardHeight)

    /** Lays [entries] out from the left of [section], narrower than [maxCardWidth] if they need to be. */
    private fun layoutSection(
        entries: List<BankEntry>,
        section: Rectangle,
        maxCardWidth: Float = UiMetrics.bankCardWidth
    ) {
        if (entries.isEmpty()) return
        val gaps = (entries.size - 1) * UiMetrics.bankCardGap
        val cardWidth = minOf(maxCardWidth, (section.width - gaps) / entries.size)
        var currentX = section.x
        for (entry in entries) {
            entry.bounds.set(currentX, section.y, cardWidth, section.height)
            currentX += cardWidth + UiMetrics.bankCardGap
        }
    }

    companion object {
        const val WORKER_SECTION_X = UiMetrics.bankSectionPaddingX
        private const val MACHINE_SECTION_X = WORKER_SECTION_X + UiMetrics.bankWorkerSectionWidth +
            UiMetrics.bankSectionGap + UiMetrics.bankWorkerButtonSlotWidth + UiMetrics.bankSectionGap
        const val COUNTER_ITEM_SECTION_X = UiMetrics.bankSectionPaddingX + UiMetrics.bankCounterItemHeaderWidth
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
