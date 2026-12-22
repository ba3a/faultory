package com.faultory.core.screens.shopfloor

/** What one rendered frame does to a shift. Needs no LibGDX window, so tests can run it. */
class ShiftFrameDriver(
    private val shiftLifecycle: ShiftLifecycleController,
    private val failureBlink: FailureBlinkController
) {
    fun advance(effectiveDelta: Float, onShiftEnded: () -> Unit) {
        if (!shiftLifecycle.isShiftEnded) {
            shiftLifecycle.tick(effectiveDelta)
            if (shiftLifecycle.finalizeIfNeeded()) {
                onShiftEnded()
            }
        }

        // Feedback runs on the frame clock, not on shift-clock progress, so it also ends during
        // prep and pause.
        failureBlink.update(effectiveDelta)
    }
}
