package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.content.LevelDefinition
import com.faultory.core.graphics.InterfaceActionResolver
import com.faultory.core.theme.UiSlot
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.ShiftFailureCause

class CompletionModalRenderer(
    private val level: LevelDefinition,
    private val catalogLookup: CatalogLookup,
    private val shiftLifecycle: ShiftLifecycleController,
    private val hoverState: HoverState
) : ShopFloorLayer {
    private val bounds get() = CompletionModalLayout.bounds()

    private fun buttons() = CompletionModalLayout.buttons(shiftLifecycle.nextLevel != null)

    override fun drawFill(ctx: ShopFloorRenderContext) {
        if (!shiftLifecycle.isShiftEnded) return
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
        renderer.rect(bounds.x, bounds.y + bounds.height - 16f, bounds.width, 16f)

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
        if (!shiftLifecycle.isShiftEnded) return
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
        if (!shiftLifecycle.isShiftEnded) return
        val batch = ctx.spriteBatch
        val font = ctx.font
        val titleLayout = ctx.titleLayout
        val hintLayout = ctx.hintLayout

        val completedRun = shiftLifecycle.currentSave.lastCompletedRun ?: shiftLifecycle.dayDirector.completedRunStats()
        val modalLeft = bounds.x + 32f
        var currentY = bounds.y + bounds.height - 34f

        font.color = ctx.colors { completion.titleText }
        titleLayout.setText(font, Messages.text(if (completedRun.passed) UiMessageKey.COMPLETION_PASSED else UiMessageKey.COMPLETION_FAILED))
        font.draw(batch, titleLayout, modalLeft, currentY)

        font.color = ctx.colors { completion.failureText }
        val threshold = shiftLifecycle.dayDirector.qualityThresholdPercent
        for (line in failureLines(completedRun, level.starThresholds.oneStar, threshold)) {
            currentY -= 28f
            hintLayout.setText(font, line)
            font.draw(batch, hintLayout, modalLeft, currentY)
        }

        currentY -= 28f
        font.color = ctx.colors { completion.bodyText }
        hintLayout.setText(
            font,
            Messages.format(
                UiMessageKey.COMPLETION_DELIVERY,
                completedRun.goodProductsDelivered,
                completedRun.faultyProductsDelivered,
                completedRun.goodProductsDelivered + completedRun.faultyProductsDelivered
            )
        )
        font.draw(batch, hintLayout, modalLeft, currentY)

        if (level.targetProductIds.isNotEmpty()) {
            currentY -= 28f
            hintLayout.setText(
                font,
                Messages.format(
                    UiMessageKey.COMPLETION_COUNTED,
                    level.targetProductIds.joinToString(transform = ::productDisplayName),
                    completedRun.countedProducts
                )
            )
            font.draw(batch, hintLayout, modalLeft, currentY)
        }

        currentY -= 28f
        hintLayout.setText(
            font,
            Messages.format(
                UiMessageKey.COMPLETION_THRESHOLDS,
                level.starThresholds.oneStar,
                level.starThresholds.twoStar,
                level.starThresholds.threeStar
            )
        )
        font.draw(batch, hintLayout, modalLeft, currentY)

        currentY -= 32f
        font.color = ctx.colors { accents.highlightText }
        titleLayout.setText(font, Messages.format(UiMessageKey.COMPLETION_STARS, starMeterText(completedRun.starsEarned)))
        font.draw(batch, titleLayout, modalLeft, currentY)

        currentY -= 38f
        font.color = ctx.colors { completion.mixTitleText }
        titleLayout.setText(font, Messages.text(UiMessageKey.COMPLETION_MIX))
        font.draw(batch, titleLayout, modalLeft, currentY)

        currentY -= 30f
        font.color = ctx.colors { accents.secondaryText }
        for (stats in completedRun.productDeliveryStats.sortedBy { productDisplayName(it.productId) }) {
            hintLayout.setText(
                font,
                Messages.format(
                    UiMessageKey.COMPLETION_PRODUCT_LINE,
                    productDisplayName(stats.productId),
                    stats.goodCount,
                    stats.productionDefectCount,
                    stats.sabotageCount
                )
            )
            font.draw(batch, hintLayout, modalLeft, currentY)
            currentY -= 24f
        }

        for (button in buttons()) {
            font.color = ctx.colors {
                if (hoverState.hoveredCompletionAction == button.action) {
                    accents.highlightText
                } else {
                    completion.buttonText
                }
            }
            titleLayout.setText(font, button.label)
            font.draw(
                batch,
                titleLayout,
                button.bounds.x + 18f,
                button.bounds.y + button.bounds.height / 2f + 8f
            )
        }
    }

    private fun productDisplayName(productId: String): String {
        return Messages.catalog(CatalogMessageKey.PRODUCT_DISPLAYNAME, productId)
    }

    private fun starMeterText(starsEarned: Int): String {
        return buildString {
            repeat(3) { index ->
                append(if (index < starsEarned) "[*]" else "[ ]")
                if (index < 2) {
                    append(' ')
                }
            }
        }
    }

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

    }
}
