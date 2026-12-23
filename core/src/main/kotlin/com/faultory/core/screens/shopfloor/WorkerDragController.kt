package com.faultory.core.screens.shopfloor

import com.faultory.core.config.UiMetrics
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.TileCoordinate
import kotlin.math.hypot

/**
 * Drag of a hired worker onto a machine or a belt-side post. A press is only a candidate; it becomes
 * a drag once the pointer travels far enough, measured in UI units so that zoom does not change it.
 */
class WorkerDragController(
    private val shopFloor: ShopFloor,
    private val assignments: AssignmentCommands
) {
    private class DragState(val workerId: String, val startUiX: Float, val startUiY: Float) {
        var isPastThreshold = false
    }

    private var dragState: DragState? = null

    /** True from the press on a worker until the release or a cancel. */
    val isActive: Boolean
        get() = dragState != null

    /** The worker under an actual drag; null for a press that has not moved far enough. */
    val draggedWorkerId: String?
        get() = dragState?.takeIf { it.isPastThreshold }?.workerId

    fun tryStart(hoveredTile: TileCoordinate?, uiX: Float, uiY: Float): Boolean {
        val worker = hoveredTile?.let(shopFloor::objectAt) as? PlacedShopObject.Worker
        if (worker == null || worker.isSpawned) return false

        dragState = DragState(worker.id, uiX, uiY)
        return true
    }

    fun move(uiX: Float, uiY: Float) {
        val state = dragState ?: return
        if (hypot(uiX - state.startUiX, uiY - state.startUiY) >= UiMetrics.machineDragMinimumMagnitudePx) {
            state.isPastThreshold = true
        }
    }

    /** [dropTile] is the tile picked in the world, or null when the pointer is over chrome. */
    fun finish(dropTile: TileCoordinate?, uiX: Float, uiY: Float): Boolean {
        if (dragState == null) return false
        move(uiX, uiY)
        val workerId = draggedWorkerId
        // Cleared after assigning: listeners to the assignment can then tell that a drag made it.
        if (workerId != null) {
            assignments.targetAt(dropTile)?.let { assignments.assign(workerId, it) }
        }
        dragState = null
        return true
    }

    fun cancel() {
        dragState = null
    }
}
