package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.config.UiMetrics
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey

enum class CompletionAction {
    REPLAY_LEVEL,
    NEXT_LEVEL,
    BACK_TO_FACTORY_MAP
}

data class CompletionButton(
    val action: CompletionAction,
    val label: String,
    val bounds: Rectangle
)

object CompletionModalLayout {
    fun bounds(): Rectangle {
        return Rectangle(
            (GameConfig.virtualWidth - UiMetrics.completionModalWidth) / 2f,
            (GameConfig.virtualHeight - UiMetrics.completionModalHeight) / 2f,
            UiMetrics.completionModalWidth,
            UiMetrics.completionModalHeight
        )
    }

    /** The middle of the star at [index]. */
    fun starX(index: Int): Float = bounds().x + UiMetrics.completionScoreX + (index - 1) * UiMetrics.completionStarGap

    fun deliveriesX(): Float = bounds().x + UiMetrics.completionDeliveriesX

    fun buttons(hasNextLevel: Boolean): List<CompletionButton> {
        val bounds = bounds()
        val actions = buildList {
            add(CompletionAction.REPLAY_LEVEL)
            if (hasNextLevel) {
                add(CompletionAction.NEXT_LEVEL)
            }
            add(CompletionAction.BACK_TO_FACTORY_MAP)
        }
        val totalWidth = actions.size * UiMetrics.completionModalButtonWidth +
            (actions.size - 1) * UiMetrics.completionModalButtonGap
        val startX = bounds.x + (bounds.width - totalWidth) / 2f
        val y = bounds.y + UiMetrics.completionModalPadding
        return actions.mapIndexed { index, action ->
            CompletionButton(
                action = action,
                label = when (action) {
                    CompletionAction.REPLAY_LEVEL -> Messages.text(UiMessageKey.COMPLETION_REPLAY)
                    CompletionAction.NEXT_LEVEL -> Messages.text(UiMessageKey.COMPLETION_NEXT)
                    CompletionAction.BACK_TO_FACTORY_MAP -> Messages.text(UiMessageKey.COMPLETION_BACK)
                },
                bounds = Rectangle(
                    startX + index * (
                        UiMetrics.completionModalButtonWidth +
                            UiMetrics.completionModalButtonGap
                        ),
                    y,
                    UiMetrics.completionModalButtonWidth,
                    UiMetrics.completionModalButtonHeight
                )
            )
        }
    }
}
