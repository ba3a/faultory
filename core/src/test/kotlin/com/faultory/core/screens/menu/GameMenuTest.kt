package com.faultory.core.screens.menu

import com.badlogic.gdx.Input
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.Viewport
import com.faultory.core.audio.InterfaceSound
import com.faultory.core.audio.SoundLayer
import com.faultory.core.config.GameConfig
import com.faultory.core.controls.ControlAction
import com.faultory.core.controls.KeyBindings
import com.faultory.core.i18n.LocaleManager
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.SupportedLocale
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.i18n.useShippedTexts
import com.faultory.core.save.InMemoryTutorialProgressRepository
import com.faultory.core.save.LocalPlayerPreferencesRepository
import com.faultory.core.screens.worldview.CameraBounds
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.PlayWindow
import com.faultory.core.screens.worldview.PointerState
import com.faultory.core.settings.GameWindow
import com.faultory.core.settings.PlayerSettings
import com.faultory.core.settings.SoundSettings
import com.faultory.core.settings.WindowSettings
import com.faultory.core.shop.CameraFraming
import com.faultory.core.shop.TileRect
import com.faultory.core.tutorial.TutorialSettings
import java.nio.file.Files
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Drives the real pages through the real input, as a player does. */
class GameMenuTest {
    private val file = Files.createTempDirectory("menu").resolve("preferences.json").toFile()
    private val preferences = LocalPlayerPreferencesRepository(handleFactory = { FileHandle(file) })
    private var isShown = true
    private var opened = 0
    private var closed = 0
    private val done = mutableListOf<String>()
    private val heard = mutableListOf<InterfaceSound>()
    private val window = object : GameWindow {
        override fun setFullscreen(isFullscreen: Boolean) = true
        override fun setVsync(isEnabled: Boolean) = Unit
    }
    private val keys = KeyBindings(preferences)
    private val menu = GameMenu(
        visibility = { it != ChromeElement.GAME_MENU || isShown },
        textHeight = ::estimatedHeight,
        keys = keys,
        onOpened = { opened++ },
        onClosed = { closed++ },
        onSound = { heard += it }
    )
    private val pages = pagesFor(window)
    private val screen = object : Viewport() {
        override fun unproject(touchCoords: Vector3): Vector3 = touchCoords
    }
    private val grounds = TileRect(0, 0, 60, 34)
    private val bounds = CameraBounds.of(CameraFraming(grounds, grounds.expandedBy(8)), PlayWindow(0f, 1600f, 0f, 900f))
    private val windowSettings = WindowSettings(preferences, window)
    private val input = MenuInput(menu, PointerState(screen, screen, bounds), keys, windowSettings::toggleFullscreen)

    @BeforeTest
    fun setUp() = useShippedTexts()

    private fun pagesFor(window: GameWindow?) = MenuPages(
        menu = menu,
        tutorial = TutorialSettings(preferences, InMemoryTutorialProgressRepository()),
        settings = PlayerSettings(WindowSettings(preferences, window), SoundSettings(preferences), keys),
        levels = emptyList(),
        quit = { done += "quit" },
        onTutorialChanged = { done += "tutorial" }
    )

    private fun openMain() = menu.open(pages.main(resetProgress = { done += "reset" }))

    private fun openPause() = menu.open(pages.pause({ done += "restart" }, { done += "leave" }))

    private fun labels() = assertNotNull(menu.page).items.map { it.label() }

    private fun click(label: UiMessageKey) {
        val area = requireNotNull(menu.layout()).items[labels().indexOf(Messages.text(label))]
        val x = (area.x + area.width / 2).toInt()
        val y = (area.y + area.height / 2).toInt()
        assertTrue(input.touchDown(x, y, 0, Input.Buttons.LEFT))
    }

    @Test
    fun `a closed menu leaves input to the screen, and an open one takes it but for releases`() {
        assertFalse(input.keyDown(Input.Keys.SPACE))
        assertFalse(input.touchDown(800, 450, 0, Input.Buttons.LEFT))
        assertFalse(input.scrolled(0f, 1f))

        openPause()

        assertTrue(input.keyDown(Input.Keys.Q))
        assertTrue(input.touchDown(1, 1, 0, Input.Buttons.RIGHT))
        assertTrue(input.mouseMoved(1, 1))
        assertTrue(input.scrolled(0f, 1f))
        assertFalse(input.keyUp(Input.Keys.W))
        assertFalse(input.touchUp(1, 1, 0, Input.Buttons.LEFT))
        assertTrue(menu.isOpen)
    }

    @Test
    fun `Esc goes back a page and then out`() {
        openPause()
        click(UiMessageKey.MENU_SETTINGS)
        assertEquals(Messages.text(UiMessageKey.MENU_SETTINGS), menu.page?.title?.invoke())

        input.keyDown(Input.Keys.ESCAPE)
        assertEquals(Messages.text(UiMessageKey.HUD_PHASE_PAUSED), menu.page?.title?.invoke())
        assertEquals(0, closed)

        input.keyDown(Input.Keys.ESCAPE)
        assertFalse(menu.isOpen)
        assertEquals(1, opened)
        assertEquals(1, closed)
    }

    @Test
    fun `restarting asks first, and Enter twice changes nothing`() {
        openPause()
        input.keyDown(Input.Keys.DOWN)
        input.keyDown(Input.Keys.ENTER)
        input.keyDown(Input.Keys.ENTER)
        assertEquals(emptyList(), done)

        click(UiMessageKey.MENU_RESTART_SHIFT)
        click(UiMessageKey.FACTORY_MAP_CONFIRM)
        assertEquals(listOf("restart"), done)
    }

    @Test
    fun `progress is reset from the main menu only, after a question`() {
        openPause()
        click(UiMessageKey.MENU_SETTINGS)
        assertFalse(Messages.text(UiMessageKey.SETTINGS_RESET_PROGRESS) in labels())

        openMain()
        click(UiMessageKey.MENU_SETTINGS)
        click(UiMessageKey.SETTINGS_RESET_PROGRESS)
        assertEquals(emptyList(), done)
        click(UiMessageKey.FACTORY_MAP_CONFIRM)
        assertEquals(listOf("reset"), done)
    }

    @Test
    fun `settings change at once and stay`() {
        openMain()
        click(UiMessageKey.MENU_SETTINGS)

        click(UiMessageKey.SETTINGS_HINTS)
        click(UiMessageKey.SETTINGS_FULLSCREEN)
        click(UiMessageKey.SETTINGS_VSYNC)
        click(UiMessageKey.SETTINGS_PAUSE_ON_FOCUS_LOSS)

        val stored = preferences.load()
        assertFalse(stored.hintsEnabled || stored.isVsyncEnabled || stored.pausesOnFocusLoss)
        assertTrue(stored.isFullscreen)
        assertEquals(listOf("tutorial"), done)
    }

    @Test
    fun `arrows step a setting both ways and press nothing else`() {
        openMain()
        input.keyDown(Input.Keys.RIGHT)
        assertTrue(menu.isOpen)
        click(UiMessageKey.MENU_SETTINGS)
        val before = LocaleManager.currentLocale

        input.keyDown(Input.Keys.RIGHT)
        assertEquals(SupportedLocale.next(before), LocaleManager.currentLocale)
        input.keyDown(Input.Keys.LEFT)
        assertEquals(before, LocaleManager.currentLocale)
    }

    @Test
    fun `a click or an arrow steps the volume of one layer and leaves the others`() {
        openPause()
        click(UiMessageKey.MENU_SETTINGS)
        click(UiMessageKey.SETTINGS_SOUND)
        click(UiMessageKey.SOUND_MACHINERY)
        input.keyDown(Input.Keys.LEFT)
        input.keyDown(Input.Keys.LEFT)

        assertEquals(mapOf(SoundLayer.MACHINERY.name to 70), preferences.load().layerVolumes)
        assertEquals("70%", requireNotNull(menu.page).items[menu.selectedIndex].value?.invoke())
    }

    @Test
    fun `a new selection and a press sound, and a pointer at rest does not`() {
        openPause()
        val second = requireNotNull(menu.layout()).items[1]
        repeat(2) { input.mouseMoved((second.x + 1).toInt(), (second.y + 1).toInt()) }
        input.keyDown(Input.Keys.ENTER)

        assertEquals(listOf(InterfaceSound.SELECT, InterfaceSound.PRESS), heard)
    }

    private fun openControls() {
        openPause()
        click(UiMessageKey.MENU_SETTINGS)
        click(UiMessageKey.SETTINGS_CONTROLS)
    }

    private fun status() = requireNotNull(menu.page).lines().single().text

    @Test
    fun `the player puts an action on another key`() {
        openControls()
        click(UiMessageKey.CONTROLS_PAN_UP)
        assertEquals(Messages.text(UiMessageKey.CONTROLS_WAITING), status())

        input.keyDown(Input.Keys.ENTER)
        assertEquals(Messages.text(UiMessageKey.CONTROLS_KEY_KEPT), status())
        assertTrue(menu.isAwaitingKey)

        input.keyDown(Input.Keys.Z)
        assertFalse(menu.isAwaitingKey)
        assertEquals(Input.Keys.Z, keys.keyOf(ControlAction.PAN_UP))
        assertEquals("Z", requireNotNull(menu.page).items[0].value?.invoke())

        click(UiMessageKey.CONTROLS_RESET)
        assertEquals(Input.Keys.W, keys.keyOf(ControlAction.PAN_UP))
    }

    @Test
    fun `the full screen key can be given away without switching the window`() {
        openControls()
        click(UiMessageKey.CONTROLS_PAUSE)
        input.keyDown(Input.Keys.F11)

        assertFalse(preferences.load().isFullscreen)
        assertEquals(Input.Keys.F11, keys.keyOf(ControlAction.PAUSE))
        input.keyDown(Input.Keys.SPACE)
        assertTrue(preferences.load().isFullscreen)
    }

    @Test
    fun `Esc or a click ends the wait and keeps the key and the page`() {
        openControls()
        val page = menu.page

        click(UiMessageKey.CONTROLS_PAN_UP)
        input.keyDown(Input.Keys.ESCAPE)
        assertFalse(menu.isAwaitingKey)

        click(UiMessageKey.CONTROLS_PAN_UP)
        input.touchDown(1, 1, 0, Input.Buttons.LEFT)
        assertFalse(menu.isAwaitingKey)

        assertEquals(page, menu.page)
        assertEquals(Input.Keys.W, keys.keyOf(ControlAction.PAN_UP))
    }

    @Test
    fun `help names the player's own keys`() {
        keys.bind(ControlAction.PAN_UP, Input.Keys.Z)
        openPause()
        click(UiMessageKey.MENU_HELP)
        click(UiMessageKey.HELP_SHOP_FLOOR)

        val inputs = requireNotNull(menu.page).lines().map { it.text }
        assertTrue(Messages.format(UiMessageKey.HELP_INPUT_DRAG_FLOOR, "Z A S D") in inputs, "$inputs")
    }

    @Test
    fun `a window that is not the player's has no settings`() {
        val fixed = pagesFor(window = null)
        menu.open(fixed.main(resetProgress = {}))
        click(UiMessageKey.MENU_SETTINGS)

        assertFalse(Messages.text(UiMessageKey.SETTINGS_FULLSCREEN) in labels())
        assertTrue(Messages.text(UiMessageKey.SETTINGS_HINTS) in labels())
    }

    @Test
    fun `a hidden menu neither opens nor holds the screen`() {
        isShown = false
        assertFalse(openPause())
        assertNull(menu.page)

        isShown = true
        openPause()
        isShown = false
        assertFalse(menu.isOpen)
        assertFalse(input.keyDown(Input.Keys.SPACE))
    }

    @Test
    fun `every page fits the screen in every language`() {
        for (locale in SupportedLocale.all) {
            LocaleManager.setLocale(locale)
            openMain()
            assertEveryPageFits(depth = 0)
            openPause()
            assertEveryPageFits(depth = 0)
        }
    }

    /** Follows every row that leads to another page. */
    private fun assertEveryPageFits(depth: Int) {
        val page = requireNotNull(menu.page)
        val panel = requireNotNull(menu.layout()).panel
        assertTrue(panel.y >= 0f && panel.height <= GameConfig.virtualHeight, "${page.title()}: $panel")
        for (item in page.items.filter { it.value == null && it.label() != Messages.text(UiMessageKey.MENU_BACK) }) {
            item.run(1)
            val next = menu.page
            if (next != null && next !== page && depth < MAX_DEPTH) {
                assertEveryPageFits(depth + 1)
                menu.back()
            }
            if (menu.page !== page) return
        }
    }

    private companion object {
        const val MAX_DEPTH = 4
        const val CHARACTER_WIDTH = 9f
        const val LINE_HEIGHT = 20f

        fun estimatedHeight(text: String, width: Float): Float =
            LINE_HEIGHT * kotlin.math.ceil(text.length * CHARACTER_WIDTH / width)
    }
}
