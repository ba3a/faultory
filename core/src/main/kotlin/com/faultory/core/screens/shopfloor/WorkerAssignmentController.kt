package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.content.WorkerRole
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.WorkerAssignmentFailureReason
import com.faultory.core.shop.WorkerAssignmentResult

class WorkerAssignmentController(
    private val shopFloor: ShopFloor,
    private val catalogLookup: CatalogLookup,
    private val bankPanel: BankPanel,
    private val failureBlink: FailureBlinkController,
    private val shiftLifecycle: ShiftLifecycleController,
    private val upgradeFlow: UpgradeFlowController
) {
    var contextMenu: ObjectContextMenuState? = null
        private set
    var hoveredContextAction: ObjectContextAction? = null
        private set
    var assignmentPendingWorkerId: String? = null
        private set

    val isContextMenuOpen: Boolean get() = contextMenu != null
    val hasPendingAssignment: Boolean get() = assignmentPendingWorkerId != null

    fun clear() {
        contextMenu = null
        hoveredContextAction = null
        assignmentPendingWorkerId = null
    }

    fun clearHover() {
        hoveredContextAction = null
    }

    fun cancelPendingAssignment() {
        assignmentPendingWorkerId = null
    }

    /** Returns true when the pointer sits over the open context menu. */
    fun updateHover(uiX: Float, uiY: Float): Boolean {
        val menu = contextMenu
        hoveredContextAction = menu?.options?.firstOrNull { it.bounds.contains(uiX, uiY) }?.action
        return menu?.bounds?.contains(uiX, uiY) == true
    }

    fun closeContextMenuIfOpen(): Boolean {
        val hadMenu = contextMenu != null
        contextMenu = null
        hoveredContextAction = null
        return hadMenu
    }

    fun handleContextMenuClick(): Boolean {
        val menu = contextMenu ?: return false
        val selectedAction = hoveredContextAction
        contextMenu = null
        hoveredContextAction = null
        return when (selectedAction) {
            ObjectContextAction.ASSIGN_TO_MACHINE -> {
                assignmentPendingWorkerId = menu.objectId
                bankPanel.clearSelection()
                true
            }

            ObjectContextAction.ASSIGN_TO_QA -> {
                bankPanel.clearSelection()
                when (shopFloor.assignWorkerToQa(menu.objectId, catalogLookup.workerProfilesById)) {
                    is WorkerAssignmentResult.Success -> shiftLifecycle.markDirty()
                    is WorkerAssignmentResult.Failure -> {}
                }
                true
            }

            ObjectContextAction.UPGRADE -> {
                bankPanel.clearSelection()
                upgradeFlow.beginUpgrade(menu.objectId)
                true
            }

            ObjectContextAction.SELL -> {
                bankPanel.clearSelection()
                shiftLifecycle.sell(menu.objectId)
                true
            }

            null -> true
        }
    }

    fun handleAssignmentClick(hoveredTile: TileCoordinate?): Boolean {
        val workerId = assignmentPendingWorkerId ?: return false
        val machine = hoveredTile?.let(shopFloor::objectAt) as? PlacedShopObject.Machine

        if (machine == null) {
            assignmentPendingWorkerId = null
            return true
        }

        return when (val result = shopFloor.assignWorkerToMachine(workerId, machine.id, catalogLookup.workerProfilesById)) {
            is WorkerAssignmentResult.Success -> {
                assignmentPendingWorkerId = null
                shiftLifecycle.markDirty()
                true
            }

            is WorkerAssignmentResult.Failure -> {
                if (result.reason in setOf(
                        WorkerAssignmentFailureReason.INELIGIBLE_OPERATOR,
                        WorkerAssignmentFailureReason.NO_FREE_NEIGHBOR_TILE,
                        WorkerAssignmentFailureReason.NO_PATH,
                        WorkerAssignmentFailureReason.MACHINE_NOT_FOUND
                    )
                ) {
                    failureBlink.start(machine.id)
                }
                true
            }
        }
    }

    fun openContextMenuForWorker(workerId: String, uiX: Float, uiY: Float) {
        val worker = shopFloor.findObjectById(workerId) ?: return
        if (worker !is PlacedShopObject.Worker) return
        val workerProfile = catalogLookup.workerProfilesById[worker.catalogId] ?: return
        val actions = buildList {
            add(ObjectContextAction.ASSIGN_TO_MACHINE)
            if (workerProfile.profileFor(WorkerRole.QA)?.isEmployableAsQa == true) {
                add(ObjectContextAction.ASSIGN_TO_QA)
            }
            if (upgradeFlow.hasUpgradesFor(workerId)) {
                add(ObjectContextAction.UPGRADE)
            }
            if (shiftLifecycle.saleQuote(workerId) != null) {
                add(ObjectContextAction.SELL)
            }
        }
        contextMenu = buildMenu(workerId, PlacedShopObjectKind.WORKER, actions, uiX, uiY)
        hoveredContextAction = contextMenu?.options?.firstOrNull()?.action
    }

    fun openContextMenuForMachine(machineId: String, uiX: Float, uiY: Float) {
        val machine = shopFloor.findObjectById(machineId) ?: return
        if (machine !is PlacedShopObject.Machine) return
        val actions = buildList {
            if (upgradeFlow.hasUpgradesFor(machineId)) {
                add(ObjectContextAction.UPGRADE)
            }
            add(ObjectContextAction.SELL)
        }
        contextMenu = buildMenu(machineId, PlacedShopObjectKind.MACHINE, actions, uiX, uiY)
        hoveredContextAction = contextMenu?.options?.firstOrNull()?.action
    }

    private fun buildMenu(
        objectId: String,
        kind: PlacedShopObjectKind,
        actions: List<ObjectContextAction>,
        uiX: Float,
        uiY: Float
    ): ObjectContextMenuState {
        val width = 188f
        val optionHeight = 38f
        val optionGap = 6f
        val padding = 6f
        val height = padding * 2f + actions.size * optionHeight + (actions.size - 1).coerceAtLeast(0) * optionGap
        val x = uiX.coerceIn(12f, GameConfig.virtualWidth - width - 12f)
        val y = uiY.coerceIn(
            GameConfig.bankHeight + 12f,
            GameConfig.virtualHeight - GameConfig.hudHeight - height - 12f
        )
        return ObjectContextMenuState(
            objectId = objectId,
            kind = kind,
            bounds = Rectangle(x, y, width, height),
            options = actions.mapIndexed { index, action ->
                ObjectContextMenuOption(
                    action = action,
                    bounds = Rectangle(
                        x + padding,
                        y + height - padding - optionHeight - index * (optionHeight + optionGap),
                        width - padding * 2f,
                        optionHeight
                    )
                )
            }
        )
    }

    /** Asked on every draw, so the sale price follows the phase while the menu is open. */
    fun labelFor(objectId: String, action: ObjectContextAction): String = when (action) {
        ObjectContextAction.ASSIGN_TO_MACHINE -> Messages.text(UiMessageKey.CONTEXT_ASSIGN_MACHINE)
        ObjectContextAction.ASSIGN_TO_QA -> Messages.text(UiMessageKey.CONTEXT_ASSIGN_QA)
        ObjectContextAction.UPGRADE -> Messages.text(UiMessageKey.CONTEXT_UPGRADE)
        ObjectContextAction.SELL ->
            Messages.format(UiMessageKey.CONTEXT_SELL, shiftLifecycle.saleQuote(objectId) ?: 0)
    }
}
