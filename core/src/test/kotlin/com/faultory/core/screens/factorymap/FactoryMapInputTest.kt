package com.faultory.core.screens.factorymap

import com.badlogic.gdx.Input
import com.badlogic.gdx.math.Intersector
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.controls.ControlAction
import com.faultory.core.screens.worldview.CameraShot
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FactoryMapInputTest {
    private val map = MapHarness()

    private fun doubleClick(levelId: String) {
        val (x, y) = map.screenOf(levelId)
        map.click(x, y)
        map.click(x, y)
    }

    private fun clickButton(action: CardAction) {
        val card = requireNotNull(map.hud.placedCard())
        val button = card.layout.buttons.first { it.action == action }
        map.click(
            (card.bounds.x + button.bounds.centerX()).toInt(),
            (card.bounds.y + button.bounds.centerY()).toInt()
        )
    }

    private fun press(vararg keys: Int) = keys.forEach {
        assertTrue(map.input.keyDown(it))
        map.frames(FRAMES_TO_SETTLE)
    }

    private fun playReturnScene() =
        map.returnScene.start(ReturnScript("a", starsBefore = 0, stars = 1, beltIds = emptySet(), null))

    private fun assertNothingHappened() {
        assertFalse(map.returnScene.isPlaying)
        assertNull(map.controller.selectedLevelId)
        assertNull(map.controller.openCard)
        assertTrue(map.opened.isEmpty() && map.clicked.isEmpty() && map.menuOpened == 0)
    }

    @Test
    fun `a key that skips the return scene does nothing else`() {
        playReturnScene()

        press(Input.Keys.ENTER)

        assertNothingHappened()
    }

    @Test
    fun `any key skips, the camera's included`() {
        playReturnScene()

        press(Input.Keys.W)

        assertNothingHappened()
    }

    @Test
    fun `a click that skips the return scene does nothing else`() {
        playReturnScene()
        val (x, y) = map.screenOf("a")

        map.click(x, y)

        assertNothingHappened()

        map.click(x, y)
        assertEquals(OpenCard.Level("a"), map.controller.openCard)
        assertTrue(map.opened.isEmpty())
    }

    @Test
    fun `any mouse button skips`() {
        playReturnScene()

        assertTrue(map.input.touchDown(10, 10, 0, Input.Buttons.RIGHT))

        assertNothingHappened()
    }

    @Test
    fun `the wheel neither skips nor moves the camera during the return scene`() {
        playReturnScene()

        assertTrue(map.input.scrolled(0f, 1f))

        assertTrue(map.returnScene.isPlaying)
    }

    @Test
    fun `a single click selects and opens the card but never starts`() {
        LEVEL_IDS.forEach { levelId ->
            val (x, y) = map.screenOf(levelId)
            map.click(x, y)
            map.frames(FRAMES_TO_SETTLE)

            assertEquals(levelId, map.controller.selectedLevelId)
            assertEquals(OpenCard.Level(levelId), map.controller.openCard)
        }
        assertTrue(map.opened.isEmpty() && map.restarted.isEmpty())
    }

    @Test
    fun `every unlocked level starts with the mouse, by double-click or by Play`() {
        listOf("a", "started", "unplaced").forEach { levelId ->
            doubleClick(levelId)
            map.frames(FRAMES_TO_SETTLE)
            clickButton(CardAction.PLAY)
        }

        assertEquals(listOf("a", "a", "started", "started", "unplaced", "unplaced"), map.opened)
    }

    @Test
    fun `the card key follows its binding`() {
        map.keys.bind(ControlAction.PAUSE, Input.Keys.P)

        assertFalse(map.input.keyDown(Input.Keys.SPACE))
        press(Input.Keys.P)
        assertEquals(OpenCard.Level("a"), map.controller.openCard)
        press(Input.Keys.P)
        assertNull(map.controller.openCard)
    }

    @Test
    fun `every unlocked level starts with the keyboard`() {
        press(Input.Keys.ENTER, Input.Keys.ENTER)
        press(Input.Keys.RIGHT, Input.Keys.RIGHT, Input.Keys.RIGHT, Input.Keys.RIGHT)
        assertEquals("started", map.controller.selectedLevelId)
        press(Input.Keys.SPACE, Input.Keys.ENTER)
        press(Input.Keys.DOWN, Input.Keys.ENTER, Input.Keys.ENTER)
        press(Input.Keys.UP, Input.Keys.RIGHT, Input.Keys.RIGHT)
        press(Input.Keys.ENTER, Input.Keys.ENTER, Input.Keys.ENTER)

        assertEquals(listOf("a", "started", "unplaced"), map.opened)
        assertEquals(listOf("finished"), map.restarted)
    }

    @Test
    fun `a locked level never starts`() {
        doubleClick("locked")
        map.frames(FRAMES_TO_SETTLE)
        clickButton(CardAction.PLAY)
        press(Input.Keys.ENTER, Input.Keys.ENTER)

        assertEquals(OpenCard.Level("locked"), map.controller.openCard)
        assertNull(map.controller.confirmation)
        assertTrue(map.opened.isEmpty() && map.restarted.isEmpty())
    }

    @Test
    fun `two clicks far apart in time are not a double-click`() {
        val (x, y) = map.screenOf("a")
        map.click(x, y)
        map.frames(FRAMES_TO_SETTLE)
        map.click(x, y)

        assertTrue(map.opened.isEmpty())
    }

    @Test
    fun `Play on a finished level asks first - Esc stays, Enter starts a new run`() {
        doubleClick("finished")
        assertEquals(Confirmation("finished", ConfirmationKind.REPLAY), map.controller.confirmation)
        press(Input.Keys.ESCAPE)
        assertNull(map.controller.confirmation)
        assertTrue(map.restarted.isEmpty())

        press(Input.Keys.ENTER, Input.Keys.ENTER)

        assertEquals(listOf("finished"), map.restarted)
        assertTrue(map.opened.isEmpty())
    }

    @Test
    fun `Restart of an unfinished shift asks first and its buttons answer`() {
        val (x, y) = map.screenOf("started")
        map.click(x, y)
        clickButton(CardAction.RESTART)
        assertEquals(ConfirmationKind.RESTART, map.controller.confirmation?.kind)

        map.click(MapHud.cancelBounds.centerX().toInt(), MapHud.cancelBounds.centerY().toInt())
        assertNull(map.controller.confirmation)
        clickButton(CardAction.RESTART)
        map.click(MapHud.confirmBounds.centerX().toInt(), MapHud.confirmBounds.centerY().toInt())

        assertEquals(listOf("started"), map.restarted)
    }

    @Test
    fun `empty ground and Esc close the card, and the press is left to the camera`() {
        val (x, y) = map.screenOf("a")
        map.click(x, y)
        assertFalse(map.input.touchDown(5, 890, 0, Input.Buttons.LEFT))
        assertNull(map.controller.openCard)

        map.click(x, y)
        press(Input.Keys.ESCAPE)
        assertNull(map.controller.openCard)
        assertFalse(map.input.keyDown(Input.Keys.D))
    }

    @Test
    fun `Esc with no card and the menu button both open the menu`() {
        press(Input.Keys.ESCAPE)
        assertEquals(1, map.menuOpened)

        val button = MapHud.menuButtonBounds
        map.click(button.centerX().toInt(), button.centerY().toInt())
        assertEquals(2, map.menuOpened)
    }

    @Test
    fun `hover names at once and its timer runs while it rests`() {
        val (x, y) = map.screenOf("a")
        map.input.mouseMoved(x, y)
        assertEquals(MapTarget.Level("a"), map.controller.hovered)
        assertEquals(0f, map.controller.hoverSeconds)

        map.frames(FRAMES_TO_SETTLE)
        assertTrue(map.controller.hoverSeconds >= 0.6f)

        map.input.mouseMoved(5, 890)
        assertNull(map.controller.hovered)
    }

    @Test
    fun `a prop with a text opens a text card`() {
        val prop = map.hud.uiBounds(map.layout.drawOrder.filterIsInstance<MapDrawItem.Prop>().single().bounds)
        map.click(prop.centerX().toInt(), prop.centerY().toInt())

        assertEquals(OpenCard.Text("notice", "notice-text"), map.controller.openCard)
    }

    @Test
    fun `a plot actor opens a text card where it stood, and every click is reported`() {
        val actor = MapTarget.Actor("protester", "protest-text", Rectangle(100f, 100f, 80f, 80f))

        map.controller.click(actor)

        assertEquals(OpenCard.ActorText("protest-text", actor.bounds), map.controller.openCard)
        assertEquals(listOf<MapTarget>(actor), map.clicked)
    }

    @Test
    fun `a prop a stage hides cannot be hit`() {
        val prop = map.layout.drawOrder.filterIsInstance<MapDrawItem.Prop>().single().bounds

        assertNull(map.layout.hitTest(prop.centerX(), prop.centerY()) { false })
    }

    @Test
    fun `the card never covers its building, even after a click at the closest zoom`() {
        map.camera.stepZoom(2, 800f, 450f)
        map.frames(FRAMES_TO_SETTLE)
        val (x, y) = map.screenOf("locked")
        assertTrue(map.controller.hovered == null)

        map.click(x.coerceIn(1, 1599), y)
        map.frames(FRAMES_TO_SETTLE)

        val card = assertNotNull(map.hud.placedCard())
        assertFalse(card.bounds.overlaps(map.hud.uiBounds(requireNotNull(map.layout.building("locked")).bounds)))
        assertEquals(MapTarget.Level("locked"), map.layout.hitTest(map.pointer.worldX, map.pointer.worldY))
    }

    @Test
    fun `selecting a building off screen moves the camera to it`() {
        map.camera.stepZoom(2, 800f, 450f)
        map.frames(FRAMES_TO_SETTLE)

        repeat(4) { press(Input.Keys.RIGHT) }

        val shown = map.hud.uiBounds(requireNotNull(map.layout.building(map.controller.selectedLevelId!!)).bounds)
        assertTrue(shown.x >= 0f && shown.x + shown.width <= 1600f)
    }

    @Test
    fun `a press inside a card that lies over the menu button never reaches the button`() {
        map.camera.glideTo(CameraShot(1350f, 450f, 1f, 0.1f))
        map.frames(FRAMES_TO_SETTLE)
        val (x, y) = map.screenOf("finished")
        map.click(x, y)
        map.frames(FRAMES_TO_SETTLE)
        val card = requireNotNull(map.hud.placedCard())
        val control = MapHud.menuButtonBounds
        val overlap = Rectangle()
        assertTrue(Intersector.intersectRectangles(card.bounds, control, overlap))

        map.click(overlap.centerX().toInt(), overlap.centerY().toInt())

        assertEquals(0, map.menuOpened)
        assertEquals(OpenCard.Level("finished"), map.controller.openCard)
    }

    @Test
    fun `a card opened from the keyboard finds room after the camera has glided to its building`() {
        map.camera.stepZoom(2, 800f, 450f)
        map.frames(FRAMES_TO_SETTLE)
        map.camera.glideTo(CameraShot(1600f, 450f, map.camera.targetZoom))
        map.frames(FRAMES_TO_SETTLE)

        press(Input.Keys.ENTER)

        assertEquals(OpenCard.Level("a"), map.controller.openCard)
        assertNotNull(map.hud.placedCard())
    }

    @Test
    fun `with cards hidden nothing waits on an unseen one`() {
        val hidden = MapHarness(ChromeVisibility { it != ChromeElement.MAP_CARD })
        hidden.controller.keyDown(Input.Keys.ENTER)

        assertEquals(listOf("a"), hidden.opened)
        assertNull(hidden.controller.openCard)
    }

    private companion object {
        /** Longer than a double-click and than any camera move. */
        const val FRAMES_TO_SETTLE = 60
    }
}
