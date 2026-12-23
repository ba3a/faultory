package com.faultory.core.tutorial

import com.faultory.core.content.PurchaseOffer

/** What the hint engine reads from the screen. Read-only: a hint never drives the interface. */
interface HintUiState {
    val selectedCard: PurchaseOffer?

    /** The worker under an actual drag. */
    val draggedWorkerId: String?

    /** The worker whose assignment waits for a target click. */
    val pendingAssignmentWorkerId: String?

    /** The object whose context menu is open. */
    val menuObjectId: String?

    val isPaused: Boolean

    /** A modal or an item card is open. */
    val isModalOpen: Boolean

    /** What the quality meter shows. */
    val isQualityBelowThreshold: Boolean
}
