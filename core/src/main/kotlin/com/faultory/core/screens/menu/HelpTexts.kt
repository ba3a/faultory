package com.faultory.core.screens.menu

import com.faultory.core.i18n.UiMessageKey

/** A paragraph, or with a [detail] an input and what it does. */
data class HelpLine(val text: UiMessageKey, val detail: UiMessageKey? = null)

/** What the help and credits pages say, in reading order. */
object HelpTexts {
    val goal = listOf(
        HelpLine(UiMessageKey.HELP_GOAL_DELIVER),
        HelpLine(UiMessageKey.HELP_GOAL_QUALITY),
        HelpLine(UiMessageKey.HELP_GOAL_PREP),
        HelpLine(UiMessageKey.HELP_GOAL_STAFF),
        HelpLine(UiMessageKey.HELP_GOAL_SUPPLY)
    )

    val shopFloor = listOf(
        HelpLine(UiMessageKey.HELP_INPUT_BANK, UiMessageKey.HELP_DOES_BANK),
        HelpLine(UiMessageKey.HELP_INPUT_CARD, UiMessageKey.HELP_DOES_CARD),
        HelpLine(UiMessageKey.HELP_INPUT_DRAG_WORKER, UiMessageKey.HELP_DOES_DRAG_WORKER),
        HelpLine(UiMessageKey.HELP_INPUT_DRAG_MACHINE, UiMessageKey.HELP_DOES_DRAG_MACHINE),
        HelpLine(UiMessageKey.HELP_INPUT_UNIT_MENU, UiMessageKey.HELP_DOES_UNIT_MENU),
        HelpLine(UiMessageKey.HELP_INPUT_SPACE, UiMessageKey.HELP_DOES_PAUSE),
        HelpLine(UiMessageKey.HELP_INPUT_DRAG_FLOOR, UiMessageKey.HELP_DOES_PAN),
        HelpLine(UiMessageKey.HELP_INPUT_WHEEL, UiMessageKey.HELP_DOES_ZOOM),
        HelpLine(UiMessageKey.HELP_INPUT_ESC, UiMessageKey.HELP_DOES_ESC),
        HelpLine(UiMessageKey.HELP_INPUT_F11, UiMessageKey.HELP_DOES_FULLSCREEN)
    )

    val factoryMap = listOf(
        HelpLine(UiMessageKey.HELP_INPUT_CLICK_BUILDING, UiMessageKey.HELP_DOES_OPEN_CARD),
        HelpLine(UiMessageKey.HELP_INPUT_DOUBLE_CLICK, UiMessageKey.HELP_DOES_START_LEVEL),
        HelpLine(UiMessageKey.HELP_INPUT_ARROWS, UiMessageKey.HELP_DOES_SELECT),
        HelpLine(UiMessageKey.HELP_INPUT_ENTER, UiMessageKey.HELP_DOES_ENTER),
        HelpLine(UiMessageKey.HELP_INPUT_DRAG_MAP, UiMessageKey.HELP_DOES_PAN),
        HelpLine(UiMessageKey.HELP_INPUT_WHEEL, UiMessageKey.HELP_DOES_ZOOM),
        HelpLine(UiMessageKey.HELP_INPUT_ESC, UiMessageKey.HELP_DOES_MAP_ESC),
        HelpLine(UiMessageKey.HELP_INPUT_F11, UiMessageKey.HELP_DOES_FULLSCREEN)
    )

    val credits = listOf(
        HelpLine(UiMessageKey.CREDITS_GAME),
        HelpLine(UiMessageKey.CREDITS_ENGINE),
        HelpLine(UiMessageKey.CREDITS_FONT)
    )
}
