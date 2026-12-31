package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.MathUtils
import com.faultory.core.effects.Burst
import com.faultory.core.effects.CashText
import com.faultory.core.effects.Flash
import com.faultory.core.graphics.ArtFrame
import com.faultory.core.graphics.ArtSource
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.scenery.PositionHash
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility
import kotlin.math.abs

/**
 * Draws the [effects] over the floor, from art or from its stand-in shapes. The puffs belong to the
 * world; the floating prices are interface, so [visibility] can hide them.
 */
class FloorEffectsRenderer(
    private val effects: FloorEffects,
    private val art: ArtSource,
    private val visibility: ChromeVisibility
) : ShopFloorLayer {
    private val framesByNumber = HashMap<Int, ArtFrame>()
    private val glyphs = GlyphLayout()
    private val shade = Color()

    override fun prepare(ctx: ShopFloorRenderContext) {
        framesByNumber.clear()
        for (effect in effects.active) {
            val skinId = effect.spec.skinId ?: continue
            art.frame(skinId, SpriteAction.IDLE.id, effect.elapsed)?.let { framesByNumber[effect.number] = it }
        }
    }

    override fun drawFill(ctx: ShopFloorRenderContext) {
        for (effect in effects.active) {
            if (effect.number in framesByNumber || effect.progress >= 1f) continue
            effect.spec.flash?.let { drawFlash(ctx, effect, it) }
            effect.spec.burst?.let { drawBurst(ctx, effect, it) }
        }
    }

    private fun drawFlash(ctx: ShopFloorRenderContext, effect: LiveEffect, flash: Flash) {
        ctx.shapeRenderer.color = faded(ctx, flash.color, 1f - effect.progress)
        ctx.shapeRenderer.circle(effect.x, effect.y, flash.radius * Interpolation.pow2Out.apply(effect.progress))
    }

    private fun drawBurst(ctx: ShopFloorRenderContext, effect: LiveEffect, burst: Burst) {
        if (burst.colors.isEmpty()) return
        val progress = effect.progress
        val flown = Interpolation.pow2Out.apply(progress)
        for (bit in 0 until burst.bits) {
            val degrees = FULL_TURN * (bit + unit(effect, bit, Aspect.TURN)) / burst.bits
            val reach = burst.reach * flown * (NEAREST + (1f - NEAREST) * unit(effect, bit, Aspect.REACH))
            val size = burst.size * (1f - progress)
            ctx.shapeRenderer.color = faded(ctx, burst.colors[bit % burst.colors.size], 1f)
            ctx.shapeRenderer.rect(
                effect.x + MathUtils.cosDeg(degrees) * reach - size / 2f,
                effect.y + MathUtils.sinDeg(degrees) * reach - burst.drop * progress * progress - size / 2f,
                size,
                size
            )
        }
    }

    override fun drawSprite(ctx: ShopFloorRenderContext) {
        for (effect in effects.active) {
            val frame = framesByNumber[effect.number] ?: continue
            if (effect.progress >= 1f) continue
            val width = frame.width.toFloat()
            val height = frame.height.toFloat()
            ctx.spriteBatch.draw(frame.region, effect.x - width / 2f, effect.y - height / 2f, width, height)
        }
    }

    override fun drawText(ctx: ShopFloorRenderContext) {
        if (!visibility.isVisible(ChromeElement.CASH_TEXTS)) return
        for (effect in effects.active) {
            val text = effect.spec.cashText ?: continue
            if (effect.cashChange != 0 && effect.cashTextProgress < 1f) drawCash(ctx, effect, text)
        }
        ctx.font.color = Color.WHITE
    }

    private fun drawCash(ctx: ShopFloorRenderContext, effect: LiveEffect, text: CashText) {
        val isGain = effect.cashChange > 0
        val key = if (isGain) UiMessageKey.CASH_GAIN else UiMessageKey.CASH_LOSS
        val alpha = 1f - Interpolation.pow3In.apply(effect.cashTextProgress)
        val y = effect.y + CASH_LIFT + text.rise * Interpolation.pow2Out.apply(effect.cashTextProgress)
        val price = Messages.format(key, abs(effect.cashChange))
        glyphs.setText(ctx.font, price)
        val left = effect.x - glyphs.width / 2f
        val color = if (isGain) text.gainColor else text.lossColor
        // Text of a light colour over a light floor needs an edge.
        ctx.font.color = faded(ctx, ctx.colors.theme.hud.band, alpha)
        ctx.font.draw(ctx.spriteBatch, price, left + 1f, y - 1f)
        ctx.font.color = faded(ctx, color, alpha)
        ctx.font.draw(ctx.spriteBatch, price, left, y)
    }

    /** The same instance each time, so use it at once. */
    private fun faded(ctx: ShopFloorRenderContext, color: String, alpha: Float): Color {
        shade.set(ctx.colors.authored(color))
        shade.a *= alpha
        return shade
    }

    private fun unit(effect: LiveEffect, bit: Int, aspect: Aspect): Float =
        PositionHash.unitFloat(seed = 0L, salt = aspect.ordinal, x = effect.number, y = bit)

    private enum class Aspect { TURN, REACH }

    private companion object {
        const val FULL_TURN = 360f

        /** The least share of a burst's reach that a bit flies. */
        const val NEAREST = 0.5f
        const val CASH_LIFT = 24f
    }
}
