package com.faultory.core.screens.worldview

import com.badlogic.gdx.Input
import com.badlogic.gdx.InputAdapter

/** What the screen under a [CameraInput] says about when the camera may move. */
interface CameraGate {
    /** False while nothing may move the camera, such as under a modal. */
    val acceptsInput: Boolean

    /** True while a left press on the world means something else and must not grab it. */
    val isPressReserved: Boolean

    /** The player is moving the camera: close whatever is anchored to the current view. */
    fun onCameraInput()
}

/** The keys that pan each way. */
data class PanKeys(val left: Set<Int>, val right: Set<Int>, val up: Set<Int>, val down: Set<Int>) {
    val all: Set<Int> = left + right + up + down

    companion object {
        val WASD = PanKeys(
            left = setOf(Input.Keys.A),
            right = setOf(Input.Keys.D),
            up = setOf(Input.Keys.W),
            down = setOf(Input.Keys.S)
        )
        val WASD_AND_ARROWS = PanKeys(
            left = WASD.left + Input.Keys.LEFT,
            right = WASD.right + Input.Keys.RIGHT,
            up = WASD.up + Input.Keys.UP,
            down = WASD.down + Input.Keys.DOWN
        )
    }
}

/**
 * The camera's share of a world screen's input: a left press grabs the world, the wheel zooms and
 * [panKeys] pan. It sits after the screen's own input in the multiplexer, so it only ever receives
 * what the screen itself declined - a press consumed upstream never becomes a pan.
 */
class CameraInput(
    private val camera: CameraRig,
    private val pointerState: PointerState,
    private val gate: CameraGate,
    private val panKeys: PanKeys = PanKeys.WASD_AND_ARROWS
) : InputAdapter() {
    private val heldPanKeys: MutableSet<Int> = mutableSetOf()

    /** Wheel travel not yet turned into a zoom step - touchpads report fractions of a notch. */
    private var pendingScroll: Float = 0f

    override fun keyDown(keycode: Int): Boolean {
        if (keycode !in panKeys.all || !gate.acceptsInput) {
            return false
        }
        heldPanKeys += keycode
        gate.onCameraInput()
        applyPanIntent()
        return true
    }

    override fun keyUp(keycode: Int): Boolean {
        // Always honoured, even mid-modal or after the shift ends, so a key can never stay held.
        if (!heldPanKeys.remove(keycode)) {
            return false
        }
        applyPanIntent()
        return true
    }

    override fun scrolled(amountX: Float, amountY: Float): Boolean {
        if (!gate.acceptsInput) {
            return false
        }
        pendingScroll += amountY
        val notches = pendingScroll.toInt()
        if (notches != 0) {
            pendingScroll -= notches
            gate.onCameraInput()
            // Wheel toward the player (positive amountY) zooms out.
            camera.stepZoom(-notches, pointerState.uiX, pointerState.uiY)
        }
        return true
    }

    /** A left press nothing upstream wanted grabs the world, unless the screen reserves it. */
    override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
        if (button != Input.Buttons.LEFT || !gate.acceptsInput || gate.isPressReserved) {
            return false
        }
        pointerState.update(screenX, screenY)
        if (!pointerState.isOverPlayWindow) {
            return false
        }
        gate.onCameraInput()
        camera.beginGrab(pointerState.uiX, pointerState.uiY)
        return true
    }

    override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
        if (!camera.isGrabbing) {
            return false
        }
        pointerState.update(screenX, screenY)
        camera.dragTo(pointerState.uiX, pointerState.uiY)
        return true
    }

    override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
        if (button != Input.Buttons.LEFT || !camera.isGrabbing) {
            return false
        }
        pointerState.update(screenX, screenY)
        camera.dragTo(pointerState.uiX, pointerState.uiY)
        camera.release()
        return true
    }

    /** Drops held pan keys, partial wheel travel and any grab - for input being cut off or the screen hiding. */
    fun clear() {
        heldPanKeys.clear()
        pendingScroll = 0f
        camera.halt()
    }

    private fun applyPanIntent() {
        camera.setPanIntent(
            directionX = heldDirection(panKeys.right) - heldDirection(panKeys.left),
            directionY = heldDirection(panKeys.up) - heldDirection(panKeys.down)
        )
    }

    private fun heldDirection(keys: Set<Int>): Int = if (keys.any { it in heldPanKeys }) 1 else 0
}
