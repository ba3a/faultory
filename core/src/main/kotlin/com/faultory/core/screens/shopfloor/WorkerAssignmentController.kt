package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.content.CostumeDefinition
import com.faultory.core.content.WorkerRole
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.TileCoordinate

class WorkerAssignmentController(
    private val shopFloor: ShopFloor,
    private val catalogLookup: CatalogLookup,
    private val bankPanel: BankPanel,
    private val assignments: AssignmentCommands,
    private val shiftLifecycle: ShiftLifecycleController,
    private val upgradeFlow: UpgradeFlowController
) {
    var contextMenu: ObjectContextMenuState? = null
        private set
    var hoveredOption: ObjectContextMenuOption? = null
        private set
    var assignmentPendingWorkerId: String? = null
        private set

    val isContextMenuOpen: Boolean get() = contextMenu != null
    val hasPendingAssignment: Boolean get() = assignmentPendingWorkerId != null

    fun clear() {
        contextMenu = null
        hoveredOption = null
        assignmentPendingWorkerId = null
    }

    fun clearHover() {
        hoveredOption = null
    }

    fun cancelPendingAssignment() {
        assignmentPendingWorkerId = null
    }

    /** Returns true when the pointer sits over the open context menu. */
    fun updateHover(uiX: Float, uiY: Float): Boolean {
        val menu = contextMenu
        hoveredOption = menu?.options?.firstOrNull { it.bounds.contains(uiX, uiY) }
        return menu?.bounds?.contains(uiX, uiY) == true
    }

    fun closeContextMenuIfOpen(): Boolean {
        val hadMenu = contextMenu != null
        contextMenu = null
        hoveredOption = null
        return hadMenu
    }

    fun handleContextMenuClick(): Boolean {
        val menu = contextMenu ?: return false
        val selected = hoveredOption
        contextMenu = null
        hoveredOption = null
        return when (selected?.action) {
            ObjectContextAction.ASSIGN_TO_MACHINE -> {
                assignmentPendingWorkerId = menu.objectId
                bankPanel.clearSelection()
                true
            }

            ObjectContextAction.ASSIGN_TO_QA -> {
                bankPanel.clearSelection()
                assignments.assignToNearestPost(menu.objectId)
                true
            }

            ObjectContextAction.UPGRADE -> {
                bankPanel.clearSelection()
                upgradeFlow.beginUpgrade(menu.objectId)
                true
            }

            ObjectContextAction.PUT_ON_COSTUME -> {
                bankPanel.clearSelection()
                selected.costume?.let { shiftLifecycle.putOnCostume(menu.objectId, it.id) }
                true
            }

            ObjectContextAction.TAKE_OFF_COSTUME -> {
                bankPanel.clearSelection()
                shiftLifecycle.takeOffCostume(menu.objectId)
                true
            }

            ObjectContextAction.REPAIR -> {
                bankPanel.clearSelection()
                shiftLifecycle.repair(menu.objectId)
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

    fun autoAssign() {
        clear()
        assignments.autoAssign()
    }

    /** A click on a target assigns there and, if rejected, waits for another; elsewhere it cancels. */
    fun handleAssignmentClick(hoveredTile: TileCoordinate?): Boolean {
        val workerId = assignmentPendingWorkerId ?: return false
        val target = assignments.targetAt(hoveredTile)
        if (target == null || assignments.assign(workerId, target)) {
            assignmentPendingWorkerId = null
        }
        return true
    }

    fun openContextMenuForWorker(workerId: String, uiX: Float, uiY: Float) {
        val worker = shopFloor.findObjectById(workerId) ?: return
        if (worker !is PlacedShopObject.Worker) return
        val workerProfile = catalogLookup.workerProfilesById[worker.catalogId] ?: return
        // Nobody commands a worker who came by themselves, or one who is being taken away.
        if (shiftLifecycle.saleQuote(workerId) == null) return
        val rows = buildList {
            add(Row(ObjectContextAction.ASSIGN_TO_MACHINE))
            if (workerProfile.profileFor(WorkerRole.QA)?.isEmployableAsQa == true) {
                add(Row(ObjectContextAction.ASSIGN_TO_QA))
            }
            if (upgradeFlow.hasUpgradesFor(workerId)) add(Row(ObjectContextAction.UPGRADE))
            shopFloor.costumeOptionsFor(workerId, upgradeFlow.evaluationContext)
                .mapTo(this) { Row(ObjectContextAction.PUT_ON_COSTUME, it) }
            if (worker.costumeId != null) add(Row(ObjectContextAction.TAKE_OFF_COSTUME))
            add(Row(ObjectContextAction.SELL))
        }
        openMenu(workerId, PlacedShopObjectKind.WORKER, rows, uiX, uiY)
    }

    fun openContextMenuForMachine(machineId: String, uiX: Float, uiY: Float) {
        val machine = shopFloor.findObjectById(machineId) ?: return
        if (machine !is PlacedShopObject.Machine) return
        val rows = buildList {
            if (shopFloor.repairQuote(machineId) != null) add(Row(ObjectContextAction.REPAIR))
            if (upgradeFlow.hasUpgradesFor(machineId)) add(Row(ObjectContextAction.UPGRADE))
            add(Row(ObjectContextAction.SELL))
        }
        openMenu(machineId, PlacedShopObjectKind.MACHINE, rows, uiX, uiY)
    }

    private class Row(val action: ObjectContextAction, val costume: CostumeDefinition? = null)

    private fun openMenu(objectId: String, kind: PlacedShopObjectKind, rows: List<Row>, uiX: Float, uiY: Float) {
        contextMenu = buildMenu(objectId, kind, rows, uiX, uiY)
        hoveredOption = contextMenu?.options?.firstOrNull()
    }

    private fun buildMenu(
        objectId: String,
        kind: PlacedShopObjectKind,
        rows: List<Row>,
        uiX: Float,
        uiY: Float
    ): ObjectContextMenuState {
        val width = 188f
        val optionHeight = 38f
        val optionGap = 6f
        val padding = 6f
        val height = padding * 2f + rows.size * optionHeight + (rows.size - 1).coerceAtLeast(0) * optionGap
        val x = uiX.coerceIn(12f, GameConfig.virtualWidth - width - 12f)
        val y = uiY.coerceIn(
            GameConfig.bankHeight + 12f,
            GameConfig.virtualHeight - GameConfig.hudHeight - height - 12f
        )
        return ObjectContextMenuState(
            objectId = objectId,
            kind = kind,
            bounds = Rectangle(x, y, width, height),
            options = rows.mapIndexed { index, row ->
                ObjectContextMenuOption(
                    action = row.action,
                    costume = row.costume,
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

    /** Whether there is cash for [option]. Asked on every draw, as the floor goes on while the menu is open. */
    fun isAffordable(option: ObjectContextMenuOption): Boolean {
        val price = when (option.action) {
            ObjectContextAction.PUT_ON_COSTUME -> option.costume?.price
            ObjectContextAction.REPAIR -> contextMenu?.let { shopFloor.repairQuote(it.objectId) }
            else -> null
        }
        return (price ?: 0) <= shopFloor.cash
    }

    /** Asked on every draw, so the sale price follows the phase while the menu is open. */
    fun labelFor(objectId: String, option: ObjectContextMenuOption): String = when (option.action) {
        ObjectContextAction.ASSIGN_TO_MACHINE -> Messages.text(UiMessageKey.CONTEXT_ASSIGN_MACHINE)
        ObjectContextAction.ASSIGN_TO_QA -> Messages.text(UiMessageKey.CONTEXT_ASSIGN_QA)
        ObjectContextAction.UPGRADE -> Messages.text(UiMessageKey.CONTEXT_UPGRADE)
        ObjectContextAction.PUT_ON_COSTUME -> option.costume?.let {
            val name = Messages.catalog(CatalogMessageKey.COSTUME_DISPLAYNAME, it.id)
            Messages.format(UiMessageKey.CONTEXT_PUT_ON_COSTUME, name, it.price)
        }.orEmpty()
        ObjectContextAction.TAKE_OFF_COSTUME -> Messages.text(UiMessageKey.CONTEXT_TAKE_OFF_COSTUME)
        ObjectContextAction.REPAIR ->
            Messages.format(UiMessageKey.CONTEXT_REPAIR, shopFloor.repairQuote(objectId) ?: 0)
        ObjectContextAction.SELL ->
            Messages.format(UiMessageKey.CONTEXT_SELL, shiftLifecycle.saleQuote(objectId) ?: 0)
    }
}
