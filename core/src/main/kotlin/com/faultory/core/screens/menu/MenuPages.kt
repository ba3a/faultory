package com.faultory.core.screens.menu

import com.faultory.core.content.LevelDefinition
import com.faultory.core.audio.SoundLayer
import com.faultory.core.controls.ControlAction
import com.faultory.core.i18n.LocaleManager
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.SupportedLocale
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.settings.PlayerSettings
import com.faultory.core.tutorial.TutorialSettings

/** The pages of the player's menu. A screen opens [main] or [pause]; the rest follow from there. */
class MenuPages(
    private val menu: GameMenu,
    private val tutorial: TutorialSettings,
    settings: PlayerSettings,
    private val levels: List<LevelDefinition>,
    private val quit: () -> Unit,
    /** The hint switch or the learned skills changed under a running level. */
    private val onTutorialChanged: () -> Unit = {}
) {
    private val window = settings.window
    private val sound = settings.sound
    private val keys = settings.keys

    fun main(resetProgress: () -> Unit) = page(
        UiMessageKey.GAME_TITLE,
        action(UiMessageKey.FACTORY_MAP_PLAY, menu::close),
        link(UiMessageKey.MENU_SETTINGS) { settings(resetProgress) },
        link(UiMessageKey.MENU_HELP, ::help),
        link(UiMessageKey.MENU_CREDITS, ::credits),
        action(UiMessageKey.MENU_QUIT, quit)
    )

    fun pause(restartShift: () -> Unit, leaveLevel: () -> Unit) = page(
        UiMessageKey.HUD_PHASE_PAUSED,
        action(UiMessageKey.HUD_RESUME, menu::close),
        link(UiMessageKey.MENU_RESTART_SHIFT) { confirmation(UiMessageKey.FACTORY_MAP_CONFIRM_RESTART, restartShift) },
        link(UiMessageKey.MENU_SETTINGS) { settings(resetProgress = null) },
        link(UiMessageKey.MENU_HELP, ::help),
        action(UiMessageKey.COMPLETION_BACK, leaveLevel),
        action(UiMessageKey.MENU_QUIT, quit)
    )

    /** Progress is reset from the main menu only, where no level runs that would save over it. */
    private fun settings(resetProgress: (() -> Unit)?): MenuPage {
        val items = mutableListOf(
            MenuItem(
                label = { Messages.text(UiMessageKey.SETTINGS_LANGUAGE) },
                value = { SupportedLocale.displayName(LocaleManager.currentLocale) },
                run = LocaleManager::cycleLocale
            )
        )
        if (window.isAdjustable) {
            items += switch(UiMessageKey.SETTINGS_FULLSCREEN, window::isFullscreen, window::toggleFullscreen)
            items += switch(UiMessageKey.SETTINGS_VSYNC, window::isVsyncEnabled, window::toggleVsync)
            items += switch(
                UiMessageKey.SETTINGS_PAUSE_ON_FOCUS_LOSS,
                window::pausesOnFocusLoss,
                window::togglePauseOnFocusLoss
            )
        }
        items += switch(UiMessageKey.SETTINGS_HINTS, tutorial::hintsEnabled) {
            tutorial.toggleHints()
            onTutorialChanged()
        }
        items += link(UiMessageKey.SETTINGS_SOUND, ::sound)
        items += link(UiMessageKey.SETTINGS_CONTROLS, ::controls)
        items += replayTutorial()
        if (resetProgress != null) {
            items += link(UiMessageKey.SETTINGS_RESET_PROGRESS) {
                confirmation(UiMessageKey.SETTINGS_CONFIRM_RESET_PROGRESS, resetProgress)
            }
        }
        items += back()
        return MenuPage(title = { Messages.text(UiMessageKey.MENU_SETTINGS) }, items = items)
    }

    private fun sound() = MenuPage(
        title = { Messages.text(UiMessageKey.SETTINGS_SOUND) },
        items = buildList {
            add(volume(UiMessageKey.SOUND_OVERALL, sound::overallPercent, sound::stepOverall))
            SoundLayer.entries.mapTo(this) { layer ->
                volume(labelOf(layer), { sound.percentOf(layer) }) { step -> sound.step(layer, step) }
            }
            add(back())
        }
    )

    private fun labelOf(layer: SoundLayer): UiMessageKey = when (layer) {
        SoundLayer.MUSIC -> UiMessageKey.SOUND_MUSIC
        SoundLayer.MACHINERY -> UiMessageKey.SOUND_MACHINERY
        SoundLayer.WORKERS -> UiMessageKey.SOUND_WORKERS
        SoundLayer.INTERFACE -> UiMessageKey.SOUND_INTERFACE
    }

    private fun volume(label: UiMessageKey, percent: () -> Int, step: (Int) -> Unit) = MenuItem(
        label = { Messages.text(label) },
        value = { "${percent()}%" },
        run = step
    )

    private fun controls(): MenuPage {
        var awaiting: ControlAction? = null
        var isRefused = false
        val rows = ControlAction.entries.map { action ->
            MenuItem(
                label = { Messages.text(action.label) },
                value = { if (menu.isAwaitingKey && awaiting == action) AWAITED_KEY else keys.nameOf(action) },
                steps = false
            ) {
                awaiting = action
                isRefused = false
                menu.awaitKey { keycode -> keys.bind(action, keycode).also { isRefused = !it } }
            }
        }
        val status = {
            when {
                !menu.isAwaitingKey -> UiMessageKey.CONTROLS_ABOUT
                isRefused -> UiMessageKey.CONTROLS_KEY_KEPT
                else -> UiMessageKey.CONTROLS_WAITING
            }
        }
        return MenuPage(
            title = { Messages.text(UiMessageKey.SETTINGS_CONTROLS) },
            lines = { listOf(MenuLine(Messages.text(status()))) },
            items = rows + action(UiMessageKey.CONTROLS_RESET, keys::reset) + back()
        )
    }

    private fun replayTutorial(): MenuItem {
        var isReplayed = false
        return MenuItem(
            label = {
                Messages.text(
                    if (isReplayed) UiMessageKey.SETTINGS_TUTORIAL_REPLAYED else UiMessageKey.SETTINGS_REPLAY_TUTORIAL
                )
            },
            run = {
                tutorial.replayTutorial(levels)
                onTutorialChanged()
                isReplayed = true
            }
        )
    }

    private fun help() = page(
        UiMessageKey.MENU_HELP,
        link(UiMessageKey.HELP_GOAL) { text(UiMessageKey.HELP_GOAL, HelpTexts.goal) },
        link(UiMessageKey.HELP_SHOP_FLOOR) { text(UiMessageKey.HELP_SHOP_FLOOR, HelpTexts.shopFloor) },
        link(UiMessageKey.HELP_FACTORY_MAP) { text(UiMessageKey.HELP_FACTORY_MAP, HelpTexts.factoryMap) },
        back()
    )

    private fun credits() = text(UiMessageKey.MENU_CREDITS, HelpTexts.credits)

    /** Cancel is the first answer, so that a second press of the key that asked confirms nothing. */
    private fun confirmation(question: UiMessageKey, accept: () -> Unit) = MenuPage(
        title = { Messages.text(UiMessageKey.MENU_CONFIRMATION) },
        lines = { listOf(MenuLine(Messages.text(question))) },
        items = listOf(
            action(UiMessageKey.FACTORY_MAP_CANCEL, menu::back),
            action(UiMessageKey.FACTORY_MAP_CONFIRM, accept)
        )
    )

    private fun text(title: UiMessageKey, lines: List<HelpLine>) = MenuPage(
        title = { Messages.text(title) },
        lines = { lines.map { it.toMenuLine(keys) } },
        items = listOf(back())
    )

    private fun page(title: UiMessageKey, vararg items: MenuItem) =
        MenuPage(title = { Messages.text(title) }, items = items.toList())

    private fun back() = action(UiMessageKey.MENU_BACK, menu::back)

    private fun link(label: UiMessageKey, target: () -> MenuPage) = action(label) { menu.push(target()) }

    private fun action(label: UiMessageKey, run: () -> Unit) =
        MenuItem(label = { Messages.text(label) }, run = { run() })

    private fun switch(label: UiMessageKey, isOn: () -> Boolean, toggle: () -> Unit) = MenuItem(
        label = { Messages.text(label) },
        value = { Messages.text(if (isOn()) UiMessageKey.SETTINGS_ON else UiMessageKey.SETTINGS_OFF) },
        run = { toggle() }
    )

    private companion object {
        const val AWAITED_KEY = "..."
    }
}
