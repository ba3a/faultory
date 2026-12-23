package com.faultory.core.screens.shopfloor

import com.faultory.core.screens.worldview.CameraGate

/**
 * The shop's say over the camera: nothing moves it once the shift has ended or under a modal, a
 * selected bank item makes every tile a placement target (a failed placement must not turn into a
 * pan), and moving the view closes the context menu anchored to it.
 */
class ShopCameraGate(
    private val bankPanel: BankPanel,
    private val workerAssignment: WorkerAssignmentController,
    private val shiftLifecycle: ShiftLifecycleController,
    private val upgradeFlow: UpgradeFlowController
) : CameraGate {
    override val acceptsInput: Boolean
        get() = !shiftLifecycle.isShiftEnded && !upgradeFlow.isModalOpen

    override val isPressReserved: Boolean
        get() = bankPanel.selectedKey != null

    override fun onCameraInput() {
        workerAssignment.closeContextMenuIfOpen()
    }
}
