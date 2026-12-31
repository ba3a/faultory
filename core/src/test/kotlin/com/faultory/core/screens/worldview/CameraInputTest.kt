package com.faultory.core.screens.worldview

import com.badlogic.gdx.Input
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.Viewport
import com.faultory.core.controls.ControlAction
import com.faultory.core.controls.KeyBindings
import com.faultory.core.save.InMemoryPlayerPreferencesRepository
import com.faultory.core.shop.CameraFraming
import com.faultory.core.shop.TileRect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The camera and its input on a screen with no bank, HUD or shop controllers. */
class CameraInputTest {
    private val bounds = CameraBounds.of(
        CameraFraming(rest = TileRect(0, 0, 100, 100), limit = TileRect(-5, -5, 110, 110)),
        PlayWindow(minX = 0f, maxX = 1280f, minY = 0f, maxY = 720f)
    )
    private val camera = CameraRig(bounds)
    private val viewport = object : Viewport() {
        override fun unproject(touchCoords: Vector3): Vector3 = touchCoords
    }
    private val gate = object : CameraGate {
        override val acceptsInput = true
        override var isPressReserved = false
        var moves = 0
        override fun onCameraInput() {
            moves++
        }
    }
    private val keys = KeyBindings(InMemoryPlayerPreferencesRepository())
    private val input = CameraInput(camera, PointerState(viewport, viewport, bounds), gate, { PanKeys.of(keys) })

    @Test
    fun `a play window without chrome bands covers the whole screen`() {
        assertTrue(bounds.windowContains(640f, 0f))
        assertTrue(bounds.windowContains(640f, 719f))
    }

    @Test
    fun `a WASD camera leaves the arrows to the screen`() {
        val start = camera.centerX

        assertFalse(input.keyDown(Input.Keys.RIGHT))
        camera.update(0.5f)
        assertEquals(start, camera.centerX)

        assertTrue(input.keyDown(Input.Keys.D))
        camera.update(0.5f)
        assertTrue(camera.centerX > start)
        assertEquals(1, gate.moves)
    }

    @Test
    fun `a rebound key pans at once and the old one stops`() {
        val start = camera.centerX
        keys.bind(ControlAction.PAN_RIGHT, Input.Keys.L)

        assertFalse(input.keyDown(Input.Keys.D))
        assertTrue(input.keyDown(Input.Keys.L))
        camera.update(0.5f)

        assertTrue(camera.centerX > start)
    }

    @Test
    fun `a press the screen reserves never grabs the world`() {
        gate.isPressReserved = true

        assertFalse(input.touchDown(100, 100, 0, Input.Buttons.LEFT))
        assertFalse(camera.isGrabbing)

        gate.isPressReserved = false
        assertTrue(input.touchDown(100, 100, 0, Input.Buttons.LEFT))
        assertTrue(camera.isGrabbing)
    }
}
