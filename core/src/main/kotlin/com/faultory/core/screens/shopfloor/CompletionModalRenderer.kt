package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.Color
import com.faultory.core.config.GameConfig
import com.faultory.core.config.UiMetrics
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.graphics.InterfaceActionResolver
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.ShiftFailureCause
import com.faultory.core.screens.worldview.star
import com.faultory.core.theme.UiSlot

/** The results: the count and the stars on the left, and what was delivered on the right. */
class CompletionModalRenderer(
    private val level: LevelDefinition,
    private val shiftLifecycle: ShiftLifecycleController,
    private val hoverState: HoverState,
    /** How far the results have shown, or null while the shift runs. */
    private val reveal: () -> ResultsReveal?
) : ShopFloorLayer {
    private val bounds get() = CompletionModalLayout.bounds()
    private val top get() = bounds.y + bounds.height

    private fun buttons() = CompletionModalLayout.buttons(shiftLifecycle.nextLevel != null)

    override fun drawFill(ctx: ShopFloorRenderContext) {
        val shown = reveal() ?: return
        val renderer = ctx.shapeRenderer
        renderer.color = ctx.colors { completion.overlay }
        renderer.rect(0f, 0f, GameConfig.virtualWidth, GameConfig.virtualHeight)

        val panel = bounds
        ctx.art.box(ctx.artPen, UiSlot.PANEL, panel) {
            renderer.color = ctx.colors { completion.background }
            renderer.rect(panel.x, panel.y, panel.width, panel.height)
        }

        renderer.color = ctx.colors {
            if (shiftLifecycle.dayDirector.hasPassed) completion.headerPassed else completion.headerFailed
        }
        renderer.rect(panel.x, top - HEADER_HEIGHT, panel.width, HEADER_HEIGHT)

        for (index in level.starThresholds.goals.indices) {
            val x = CompletionModalLayout.starX(index)
            ctx.star(x, top - STARS_DROP, STAR_RADIUS, isEarned = false)
            if (index < shown.stars) {
                ctx.star(x, top - STARS_DROP, STAR_RADIUS * shown.starScale(index), isEarned = true)
            }
        }
        drawButtonFills(ctx)
    }

    private fun drawButtonFills(ctx: ShopFloorRenderContext) {
        val renderer = ctx.shapeRenderer
        for (button in buttons()) {
            val isHovered = hoverState.hoveredCompletionAction == button.action
            val mark = if (isHovered) ctx.colors { accents.highlight } else null
            val action = InterfaceActionResolver.actionFor(isHovered = isHovered)
            ctx.art.box(ctx.artPen, UiSlot.BUTTON, button.bounds, action, mark) {
                renderer.color = ctx.colors { if (isHovered) completion.buttonHovered else completion.button }
                renderer.rect(button.bounds.x, button.bounds.y, button.bounds.width, button.bounds.height)
            }
        }
    }

    override fun drawLine(ctx: ShopFloorRenderContext) {
        if (reveal() == null) return
        val renderer = ctx.shapeRenderer
        ctx.art.outline(UiSlot.PANEL) {
            renderer.color = ctx.colors { completion.border }
            renderer.rect(bounds.x, bounds.y, bounds.width, bounds.height)
        }

        for (button in buttons()) {
            val isHovered = hoverState.hoveredCompletionAction == button.action
            ctx.art.outline(UiSlot.BUTTON, InterfaceActionResolver.actionFor(isHovered = isHovered)) {
                renderer.color = ctx.colors { if (isHovered) accents.highlight else completion.buttonBorder }
                renderer.rect(button.bounds.x, button.bounds.y, button.bounds.width, button.bounds.height)
            }
        }
    }

    override fun drawText(ctx: ShopFloorRenderContext) {
        val shown = reveal() ?: return
        val run = shiftLifecycle.currentSave.lastCompletedRun ?: shiftLifecycle.dayDirector.completedRunStats()
        val title = if (run.passed) UiMessageKey.COMPLETION_PASSED else UiMessageKey.COMPLETION_FAILED
        ctx.write(
            ctx.largeFont,
            Messages.text(title),
            bounds.x + UiMetrics.completionModalPadding,
            top - TITLE_DROP,
            ctx.colors { completion.titleText }
        )
        drawScore(ctx, shown, run)
        drawDeliveries(ctx, run)
        drawButtonTexts(ctx)
        ctx.font.color = Color.WHITE
        ctx.largeFont.color = Color.WHITE
    }

    private fun drawScore(ctx: ShopFloorRenderContext, shown: ResultsReveal, run: CompletedRunStats) {
        val body = ctx.colors { completion.bodyText }
        level.starThresholds.goals.forEachIndexed { index, goal ->
            ctx.writeCentred(ctx.font, "$goal", CompletionModalLayout.starX(index), top - GOALS_DROP, body)
        }
        val centerX = CompletionModalLayout.starX(1)
        val titleText = ctx.colors { completion.titleText }
        ctx.writeCentred(ctx.largeFont, "${shown.count}", centerX, top - COUNT_DROP, titleText)
        ctx.writeCentred(ctx.font, countLabel(), centerX, top - COUNT_LABEL_DROP, body)
        if (!shown.isOver) return

        var y = top - VERDICT_DROP
        val qualityNeeded = shiftLifecycle.dayDirector.qualityThresholdPercent
        val failures = failureLines(run, level.starThresholds.oneStar, qualityNeeded)
        for (line in failures) {
            ctx.writeCentred(ctx.font, line, centerX, y, ctx.colors { completion.failureText })
            y -= LINE
        }
        if (failures.isEmpty()) {
            val line = nextStarLine(run, level.starThresholds)
            ctx.writeCentred(ctx.font, line, centerX, y, ctx.colors { accents.highlightText })
        }
    }

    private fun countLabel(): String = if (level.targetProductIds.isEmpty()) {
        Messages.text(UiMessageKey.COMPLETION_GOOD)
    } else {
        Messages.format(UiMessageKey.COMPLETION_COUNTED, level.targetProductIds.joinToString(transform = ::nameOf))
    }

    private fun drawDeliveries(ctx: ShopFloorRenderContext, run: CompletedRunStats) {
        val left = CompletionModalLayout.deliveriesX()
        var y = top - DELIVERIES_DROP
        val total = Messages.format(
            UiMessageKey.COMPLETION_DELIVERY,
            run.goodProductsDelivered,
            run.faultyProductsDelivered,
            run.goodProductsDelivered + run.faultyProductsDelivered
        )
        ctx.write(ctx.font, total, left, y, ctx.colors { completion.bodyText })
        y -= SECTION
        ctx.write(ctx.font, Messages.text(UiMessageKey.COMPLETION_MIX), left, y, ctx.colors { completion.mixTitleText })
        for (stats in run.productDeliveryStats.sortedBy { nameOf(it.productId) }) {
            y -= LINE
            val line = Messages.format(
                UiMessageKey.COMPLETION_PRODUCT_LINE,
                nameOf(stats.productId),
                stats.goodCount,
                stats.productionDefectCount,
                stats.sabotageCount
            )
            ctx.write(ctx.font, line, left, y, ctx.colors { accents.secondaryText })
        }
    }

    private fun drawButtonTexts(ctx: ShopFloorRenderContext) {
        for (button in buttons()) {
            val isHovered = hoverState.hoveredCompletionAction == button.action
            val area = button.bounds
            ctx.writeCentred(
                ctx.font,
                button.label,
                area.x + area.width / 2f,
                area.y + area.height / 2f + BUTTON_TEXT_LIFT,
                ctx.colors { if (isHovered) accents.highlightText else completion.buttonText }
            )
        }
    }

    private fun nameOf(productId: String): String = Messages.catalog(CatalogMessageKey.PRODUCT_DISPLAYNAME, productId)

    internal companion object {
        /** One line per cause of a failed run, so the player sees everything to fix. */
        fun failureLines(run: CompletedRunStats, oneStar: Int, qualityThresholdPercent: Float): List<String> =
            run.failureCauses.map { cause ->
                when (cause) {
                    ShiftFailureCause.TOO_FEW_PRODUCTS -> Messages.format(
                        UiMessageKey.COMPLETION_FAILURE_TOO_FEW_PRODUCTS,
                        run.countedProducts,
                        oneStar
                    )

                    ShiftFailureCause.QUALITY_TOO_LOW -> Messages.format(
                        UiMessageKey.COMPLETION_FAILURE_QUALITY_TOO_LOW,
                        // Rounded down, so a failing run never reads as the threshold itself.
                        (run.qualityPercent ?: 0f).toInt(),
                        qualityThresholdPercent.toInt()
                    )
                }
            }

        /** How close a passed run came to its next star. */
        fun nextStarLine(run: CompletedRunStats, thresholds: LevelStarThresholds): String {
            val goal = thresholds.goals.firstOrNull { it > run.countedProducts }
                ?: return Messages.text(UiMessageKey.COMPLETION_ALL_STARS)
            return Messages.format(UiMessageKey.COMPLETION_NEXT_STAR, goal - run.countedProducts)
        }

        private const val HEADER_HEIGHT = 16f
        private const val TITLE_DROP = 34f
        private const val STARS_DROP = 124f
        private const val STAR_RADIUS = 38f
        private const val GOALS_DROP = 170f
        private const val COUNT_DROP = 206f
        private const val COUNT_LABEL_DROP = 240f
        private const val VERDICT_DROP = 274f
        private const val DELIVERIES_DROP = 90f
        private const val SECTION = 40f
        private const val LINE = 26f
        private const val BUTTON_TEXT_LIFT = 6f
    }
}
