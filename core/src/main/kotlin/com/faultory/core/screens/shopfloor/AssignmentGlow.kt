package com.faultory.core.screens.shopfloor

import com.faultory.core.config.UiMetrics
import com.faultory.core.shop.AssignmentTarget
import com.faultory.core.shop.ShopFloor

/**
 * The targets to outline while a worker is dragged or an assignment is pending. Which targets are
 * valid is [ShopFloor.assignmentTargetsFor]'s answer; this only decides when to ask again.
 */
class AssignmentGlow(
    private val shopFloor: ShopFloor,
    private val catalogLookup: CatalogLookup,
    private val workerDrag: WorkerDragController,
    private val workerAssignment: WorkerAssignmentController
) {
    var targets: Set<AssignmentTarget> = emptySet()
        private set

    private var workerId: String? = null
    private var secondsSinceRefresh = 0f

    fun update(delta: Float) {
        val current = workerDrag.draggedWorkerId ?: workerAssignment.assignmentPendingWorkerId
        secondsSinceRefresh += delta
        if (current == workerId && secondsSinceRefresh < UiMetrics.assignmentGlowRefreshSeconds) return

        workerId = current
        secondsSinceRefresh = 0f
        targets = current
            ?.let { shopFloor.assignmentTargetsFor(it, catalogLookup.workerProfilesById) }
            .orEmpty()
    }
}
