package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.config.UiMetrics
import com.faultory.core.content.LevelDefinition
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.screens.worldview.star
import com.faultory.core.theme.UiSlot

/** What the shift stands at: the cash, the count on its way to the stars, the quality and the time left. */
class HudGauges(
    private val level: LevelDefinition,
    private val shiftLifecycle: ShiftLifecycleController,
    private val hudMotion: HudMotion
) : ShopFloorLayer {
    private val director get() = shiftLifecycle.dayDirector

    override fun drawFill(ctx: ShopFloorRenderContext) {
        drawCoin(ctx)

        val goals = GoalBar.bounds()
        val counted = GoalBar.fillWidth(director.countedProducts, level.starThresholds)
        drawBar(ctx, goals, counted, ctx.colors { hud.goalFill })
        GoalBar.starXs(level.starThresholds).forEachIndexed { index, x ->
            val radius = STAR_RADIUS * hudMotion.starScale(index)
            ctx.star(x, goals.y + goals.height / 2f, radius, isEarned = index < director.earnedStars)
        }

        drawQualityMeter(ctx)
        val clock = ShiftClock.bounds()
        drawBar(ctx, clock, clock.width * (1f - director.shiftProgress), ctx.colors { hud.shiftFill })
    }

    private fun drawCoin(ctx: ShopFloorRenderContext) {
        val x = UiMetrics.hudLeft + COIN_RADIUS
        val y = GameConfig.virtualHeight - CASH_TOP - COIN_RADIUS
        val area = Rectangle(x - COIN_RADIUS, y - COIN_RADIUS, 2 * COIN_RADIUS, 2 * COIN_RADIUS)
        ctx.art.icon(ctx.artPen, UiSlot.COIN, area) {
            ctx.shapeRenderer.color = ctx.colors { hud.coinRim }
            ctx.shapeRenderer.circle(x, y, COIN_RADIUS)
            ctx.shapeRenderer.color = ctx.colors { hud.coin }
            ctx.shapeRenderer.circle(x, y, COIN_RADIUS * COIN_FACE)
        }
    }

    private fun drawBar(ctx: ShopFloorRenderContext, bar: Rectangle, width: Float, fill: Color) {
        val renderer = ctx.shapeRenderer
        ctx.art.box(ctx.artPen, UiSlot.METER, bar) {
            renderer.color = ctx.colors { hud.meterTrack }
            renderer.rect(bar.x, bar.y, bar.width, bar.height)
        }
        if (width <= 0f) return
        val filled = Rectangle(bar.x, bar.y, width, bar.height)
        ctx.art.fill(ctx.artPen, filled, fill) {
            renderer.color = fill
            renderer.rect(filled.x, filled.y, filled.width, filled.height)
        }
    }

    private fun drawQualityMeter(ctx: ShopFloorRenderContext) {
        val bar = QualityMeter.bounds()
        val fill = ctx.colors { if (director.meetsQuality) hud.meterPassing else hud.meterFailing }
        drawBar(ctx, bar, QualityMeter.fillWidth(director.qualityPercent), fill)
        ctx.shapeRenderer.color = ctx.colors { hud.meterThreshold }
        ctx.shapeRenderer.rect(
            QualityMeter.thresholdX(director.qualityThresholdPercent) - METER_MARK_WIDTH / 2f,
            bar.y - METER_MARK_OVERHANG,
            METER_MARK_WIDTH,
            bar.height + METER_MARK_OVERHANG * 2f
        )
    }

    override fun drawText(ctx: ShopFloorRenderContext) {
        val font = ctx.font
        val top = GameConfig.virtualHeight

        val title = Messages.catalog(CatalogMessageKey.LEVEL_DISPLAYNAME, level.id)
        ctx.write(font, title, UiMetrics.hudLeft, top - LABEL_TOP, ctx.colors { hud.titleText })
        val cashColor = ctx.colors {
            when {
                hudMotion.cashDirection > 0 -> hud.cashGainText
                hudMotion.cashDirection < 0 -> hud.cashLossText
                else -> hud.cashText
            }
        }
        val cash = Messages.format(UiMessageKey.HUD_CASH, hudMotion.shownCash)
        ctx.write(ctx.largeFont, cash, UiMetrics.hudLeft + 2 * COIN_RADIUS + GAP, top - CASH_TOP, cashColor)

        val goals = GoalBar.bounds()
        val muted = ctx.colors { accents.secondaryText }
        ctx.write(font, goodText(), goals.x, top - LABEL_TOP, ctx.colors { hud.titleText })
        val faulty = Messages.format(UiMessageKey.HUD_FAULTY, director.deliveredFaultyProducts)
        ctx.titleLayout.setText(font, faulty)
        ctx.write(font, faulty, goals.x + goals.width - ctx.titleLayout.width, top - LABEL_TOP, muted)
        GoalBar.starXs(level.starThresholds).forEachIndexed { index, x ->
            ctx.writeCentred(font, level.starThresholds.goals[index].toString(), x, goals.y - GOAL_DROP, muted)
        }

        val quality = QualityMeter.bounds()
        ctx.writeBefore(QualityMeter.label(director.qualityPercent), quality, muted)
        val phase = phaseKey()
        val clock = ShiftClock.label(director.remainingSeconds)
        ctx.writeBefore(clock, ShiftClock.bounds(), muted)
        if (phase != null) {
            val under = ShiftClock.bounds()
            ctx.write(font, Messages.text(phase), under.x, under.y - PHASE_DROP, ctx.colors { accents.highlightText })
        }
        font.color = Color.WHITE
        ctx.largeFont.color = Color.WHITE
    }

    /** A level with target products names them, so the count is not mistaken for all good ones. */
    private fun goodText(): String {
        val targets = level.targetProductIds
        return Messages.format(
            if (targets.isEmpty()) UiMessageKey.HUD_GOOD else UiMessageKey.HUD_GOOD_TARGETS,
            director.countedProducts,
            targets.joinToString { Messages.catalog(CatalogMessageKey.PRODUCT_DISPLAYNAME, it) }
        )
    }

    private fun phaseKey(): UiMessageKey? = when {
        shiftLifecycle.isShiftEnded -> null
        shiftLifecycle.isPaused -> UiMessageKey.HUD_PHASE_PAUSED
        !director.hasStarted -> UiMessageKey.HUD_PHASE_PREP
        else -> null
    }

    /** The label of [bar], left of it. */
    private fun ShopFloorRenderContext.writeBefore(text: String, bar: Rectangle, color: Color) {
        titleLayout.setText(font, text)
        write(font, text, bar.x - GAP - titleLayout.width, bar.y + bar.height, color)
    }

    private companion object {
        const val LABEL_TOP = 12f
        const val CASH_TOP = 38f
        const val GAP = 10f
        const val COIN_RADIUS = 11f
        const val COIN_FACE = 0.75f
        const val STAR_RADIUS = 13f
        const val GOAL_DROP = 8f
        const val PHASE_DROP = 6f
        const val METER_MARK_WIDTH = 3f
        const val METER_MARK_OVERHANG = 3f
    }
}

/** From a text pass: [text] with its top left corner at ([x], [top]). */
internal fun ShopFloorRenderContext.write(font: BitmapFont, text: String, x: Float, top: Float, color: Color) {
    font.color = color
    font.draw(spriteBatch, text, x, top)
}

/** From a text pass: [text] with its middle at [centerX]. */
internal fun ShopFloorRenderContext.writeCentred(
    font: BitmapFont,
    text: String,
    centerX: Float,
    top: Float,
    color: Color
) {
    titleLayout.setText(font, text)
    write(font, text, centerX - titleLayout.width / 2f, top, color)
}
