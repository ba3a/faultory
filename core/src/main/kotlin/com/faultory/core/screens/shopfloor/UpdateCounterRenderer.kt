package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.faultory.core.config.GameConfig
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloor
import kotlin.math.ceil

/** The seconds that are left, above each machine that an update stops. */
class UpdateCounterRenderer(private val shopFloor: ShopFloor) : ShopFloorLayer {
    private val glyphs = GlyphLayout()

    override fun drawText(ctx: ShopFloorRenderContext) {
        for (machine in ctx.frame.placedObjects) {
            if (machine !is PlacedShopObject.Machine) continue
            val text = textOver(machine) ?: continue
            glyphs.setText(ctx.font, text)
            val left = shopFloor.grid.worldXFor(machine.position) + (GameConfig.tileSize - glyphs.width) / 2f
            val top = shopFloor.grid.worldYFor(machine.position) + GameConfig.tileSize + LIFT + glyphs.height
            // Text of a light colour over a light floor needs an edge.
            ctx.font.color = ctx.colors { hud.band }
            ctx.font.draw(ctx.spriteBatch, text, left + 1f, top - 1f)
            ctx.font.color = ctx.colors { machines.updateText }
            ctx.font.draw(ctx.spriteBatch, text, left, top)
        }
        ctx.font.color = Color.WHITE
    }

    /** Never 0, as the machine still stands. */
    internal fun textOver(machine: PlacedShopObject.Machine): String? =
        shopFloor.updateSecondsLeft(machine.id)
            ?.let { Messages.format(UiMessageKey.WAVE_UPDATE_SECONDS, ceil(it).toInt()) }

    private companion object {
        const val LIFT = 6f
    }
}
