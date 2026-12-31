package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.Input
import com.badlogic.gdx.InputAdapter
import com.faultory.core.config.DebugFlags
import com.faultory.core.controls.ControlAction
import com.faultory.core.controls.KeyBindings
import com.faultory.core.screens.worldview.PointerState
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloor

/** What [ShopFloorInput] hands presses, drags and keys to, and the player's [keys]. */
data class ShopFloorControllers(
    val placement: PlacementController,
    val workerAssignment: WorkerAssignmentController,
    val machineDrag: MachineDragController,
    val workerDrag: WorkerDragController,
    val upgradeFlow: UpgradeFlowController,
    val itemCard: ItemCardOverlay,
    val hints: HintClicks = HintClicks.NONE,
    val keys: KeyBindings,
    val openMenu: () -> Unit
)

class ShopFloorInput(
    private val shopFloor: ShopFloor,
    private val pointerState: PointerState,
    private val hoverState: HoverState,
    private val bankPanel: BankPanel,
    controllers: ShopFloorControllers,
    private val shiftLifecycle: ShiftLifecycleController,
    private val controlClick: ControlClick = ControlClick()
) : InputAdapter() {
    private val placement = controllers.placement
    private val workerAssignment = controllers.workerAssignment
    private val machineDrag = controllers.machineDrag
    private val workerDrag = controllers.workerDrag
    private val upgradeFlow = controllers.upgradeFlow
    private val hints = controllers.hints
    private val itemCard = controllers.itemCard
    private val openMenu = controllers.openMenu
    private val keys = controllers.keys

    override fun keyDown(keycode: Int): Boolean {
        // Ahead of the shift-ended guard so the debug view stays reachable on the summary screen.
        if (keycode == Input.Keys.F9) {
            DebugFlags.forceShapeRendering = !DebugFlags.forceShapeRendering
            return true
        }
        if (shiftLifecycle.isShiftEnded) {
            return false
        }
        if (keycode == keys.keyOf(ControlAction.PAUSE)) {
            shiftLifecycle.togglePause()
            return true
        }
        if (keycode == Input.Keys.ESCAPE) {
            if (workerDrag.isActive) {
                workerDrag.cancel()
                return true
            }
            if (itemCard.offer != null) {
                itemCard.close()
                return true
            }
            if (upgradeFlow.isModalOpen) {
                upgradeFlow.closeModal()
                return true
            }
            openMenu()
            return true
        }
        return false
    }

    override fun mouseMoved(screenX: Int, screenY: Int): Boolean {
        updatePointerState(screenX, screenY)
        if (shiftLifecycle.isShiftEnded) {
            return hoverState.hoveredCompletionAction != null
        }
        return itemCard.isPinned ||
            upgradeFlow.isModalOpen ||
            bankPanel.hoveredKey != null ||
            bankPanel.isAutoAssignHovered ||
            hoverState.hoveredTile != null ||
            hoverState.hoveredHudButton != null ||
            workerAssignment.isContextMenuOpen ||
            workerAssignment.hasPendingAssignment ||
            machineDrag.isDragging ||
            workerDrag.isActive
    }

    override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
        updatePointerState(screenX, screenY)
        if (shiftLifecycle.isShiftEnded) {
            return button == Input.Buttons.LEFT && handleCompletionClick()
        }
        // A pinned card takes the next click: one elsewhere closes it and does nothing more.
        if (itemCard.isPinned) {
            if (!itemCard.covers(pointerState.uiX, pointerState.uiY)) {
                itemCard.close()
                resolveHover()
            }
            return true
        }
        return when {
            // Consumed even over nothing, so it never turns into the camera's left-button pan.
            button == Input.Buttons.LEFT && controlClick.isHeld() -> {
                handleRightClick()
                true
            }

            button == Input.Buttons.LEFT -> handleLeftPress()
            button == Input.Buttons.RIGHT -> handleRightClick()
            else -> false
        }
    }

    override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
        if (shiftLifecycle.isShiftEnded) {
            return false
        }
        updatePointerState(screenX, screenY)
        workerDrag.move(pointerState.uiX, pointerState.uiY)
        return machineDrag.isDragging || workerDrag.isActive
    }

    override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
        if (shiftLifecycle.isShiftEnded) {
            return false
        }
        updatePointerState(screenX, screenY)
        if (button != Input.Buttons.LEFT) {
            return false
        }
        return workerDrag.finish(hoverState.hoveredTile, pointerState.uiX, pointerState.uiY) ||
            machineDrag.finish(pointerState.uiX, pointerState.uiY)
    }

    /**
     * Re-resolves hover from the last pointer position. The camera can move under a still pointer
     * (inertia, keys, a zoom, a capture glide), and without this the tile under it would go stale.
     */
    fun refreshPointer() {
        if (!pointerState.hasPosition) return
        pointerState.refresh()
        resolveHover()
    }

    /** A press or drag under way would otherwise finish under the menu. */
    fun cancelDrags() {
        machineDrag.cancel()
        workerDrag.cancel()
    }

    fun clearInteractionStateForShiftEnd() {
        bankPanel.clearSelection()
        bankPanel.clearHover()
        hoverState.clearForShiftEnd()
        workerAssignment.clear()
        machineDrag.cancel()
        workerDrag.cancel()
        upgradeFlow.closeModal()
        itemCard.close()
    }

    private fun handleLeftPress(): Boolean {
        if (upgradeFlow.isModalOpen) {
            return upgradeFlow.handleClick(pointerState.uiX, pointerState.uiY)
        }
        // The context menu draws above the hint, so it keeps its clicks.
        val isOverMenu = workerAssignment.updateHover(pointerState.uiX, pointerState.uiY)
        if (!isOverMenu && hints.closeAt(pointerState.uiX, pointerState.uiY)) {
            return true
        }
        val tile = hoverState.hoveredTile
        if (canStartDrag() && (
                machineDrag.tryStart(tile, pointerState.uiX, pointerState.uiY) ||
                    workerDrag.tryStart(tile, pointerState.uiX, pointerState.uiY)
                )
        ) {
            return true
        }
        return handleLeftClick()
    }

    private fun canStartDrag(): Boolean {
        return bankPanel.selectedKey == null &&
            !workerAssignment.hasPendingAssignment &&
            !workerAssignment.isContextMenuOpen &&
            hoverState.hoveredHudButton == null
    }

    private fun handleLeftClick(): Boolean {
        // Each of these consumes the click when it has something to do with it.
        if (pressHoveredHudButton() ||
            workerAssignment.handleContextMenuClick() ||
            workerAssignment.handleAssignmentClick(hoverState.hoveredTile)
        ) {
            return true
        }

        if (bankPanel.isAutoAssignHovered) {
            workerAssignment.autoAssign()
            return true
        }

        val bankKey = bankPanel.hoveredKey
        if (bankKey != null) {
            workerAssignment.clear()
            bankPanel.toggleSelect(bankKey)
            return true
        }

        val tile = hoverState.hoveredTile ?: return false
        return placement.attemptPlacement(tile)
    }

    private fun pressHoveredHudButton(): Boolean {
        when (hoverState.hoveredHudButton) {
            null -> return false
            HudButton.MENU -> openMenu()
            HudButton.PAUSE -> shiftLifecycle.togglePause()
            HudButton.START_SHIFT -> shiftLifecycle.startShift()
        }
        return true
    }

    private fun handleRightClick(): Boolean {
        if (workerDrag.isActive) {
            workerDrag.cancel()
            return true
        }
        if (upgradeFlow.isModalOpen) {
            upgradeFlow.closeModal()
            return true
        }
        val bankKey = bankPanel.hoveredKey
        if (bankKey != null && itemCard.pin(bankKey)) {
            workerAssignment.clear()
            machineDrag.cancel()
            return true
        }
        val target = hoverState.hoveredTile?.let(shopFloor::objectAt)
        val hadContextMenu = workerAssignment.closeContextMenuIfOpen()

        if (target == null) {
            return hadContextMenu
        }

        bankPanel.clearSelection()
        workerAssignment.cancelPendingAssignment()
        machineDrag.cancel()
        when (target) {
            is PlacedShopObject.Worker ->
                workerAssignment.openContextMenuForWorker(target.id, pointerState.uiX, pointerState.uiY)
            is PlacedShopObject.Machine ->
                workerAssignment.openContextMenuForMachine(target.id, pointerState.uiX, pointerState.uiY)
        }
        return true
    }

    private fun handleCompletionClick(): Boolean {
        return when (hoverState.hoveredCompletionAction) {
            CompletionAction.REPLAY_LEVEL -> {
                shiftLifecycle.replayLevel()
                true
            }

            CompletionAction.NEXT_LEVEL -> {
                shiftLifecycle.openNextLevel()
                true
            }

            CompletionAction.BACK_TO_FACTORY_MAP -> {
                shiftLifecycle.returnToFactoryMap()
                true
            }

            null -> false
        }
    }

    private fun updatePointerState(screenX: Int, screenY: Int) {
        pointerState.update(screenX, screenY)
        resolveHover()
    }

    private fun resolveHover() {
        val uiX = pointerState.uiX
        val uiY = pointerState.uiY

        if (shiftLifecycle.isShiftEnded) {
            hoverState.hoveredCompletionAction = CompletionModalLayout
                .buttons(shiftLifecycle.nextLevel != null)
                .firstOrNull { it.bounds.contains(uiX, uiY) }
                ?.action
            workerAssignment.clearHover()
            hoverState.hoveredHudButton = null
            bankPanel.clearHover()
            hoverState.hoveredTile = null
            hoverState.hoveredObjectId = null
            upgradeFlow.closeModal()
            return
        }

        val isUpgradeModalHovered = upgradeFlow.updateHover(uiX, uiY)
        if (isUpgradeModalHovered) {
            workerAssignment.clearHover()
            bankPanel.clearHover()
            hoverState.hoveredHudButton = null
            hoverState.hoveredTile = null
            hoverState.hoveredObjectId = null
            hoverState.hoveredCompletionAction = null
            return
        }

        val isContextMenuHovered = workerAssignment.updateHover(uiX, uiY)
        hoverState.hoveredCompletionAction = null

        val isOverItemCard = itemCard.covers(uiX, uiY)
        hoverState.hoveredHudButton = HudRenderer.visibleButtons(shiftLifecycle.dayDirector.hasStarted)
            .firstOrNull { !isOverItemCard && HudRenderer.buttonBounds(it).contains(uiX, uiY) }
        val isHudHovered = hoverState.hoveredHudButton != null
        bankPanel.updateHover(uiX, uiY, enabled = !isHudHovered && !isContextMenuHovered)
        // The world only shows through the play window; a tile scrolled under a band is not pickable.
        val isOverFloor = bankPanel.hoveredKey == null &&
            !isHudHovered &&
            !isContextMenuHovered &&
            !isOverItemCard &&
            pointerState.isOverPlayWindow
        val tile = if (isOverFloor) shopFloor.grid.tileAt(pointerState.worldX, pointerState.worldY) else null
        hoverState.hoveredTile = tile
        hoverState.hoveredObjectId = tile?.let(shopFloor::objectAt)?.id
    }
}
