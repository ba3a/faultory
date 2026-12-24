package com.faultory.core.screens.factorymap

import com.badlogic.gdx.utils.Align
import com.faultory.core.config.GameConfig
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.Messages
import com.faultory.core.screens.worldview.RenderLayer

/**
 * Name labels, in screen space: at once on the hovered building, growing to include the
 * description after a rest; always on a level without a building.
 */
class MapLabelLayer(
    private val layout: MapLayout,
    private val controller: FactoryMapController,
    private val hud: MapHud
) : RenderLayer<MapRenderContext> {
    private class Label(val text: String, val x: Float, val y: Float, val width: Float, val height: Float)

    private val labels = mutableListOf<Label>()

    override fun prepare(ctx: MapRenderContext) {
        labels.clear()
        val hovered = (controller.hovered as? MapTarget.Level)?.levelId
        for (shown in mapLabels(layout.buildings, hovered, controller.hoverSeconds, controller.openCard)) {
            var text = Messages.catalog(CatalogMessageKey.LEVEL_DISPLAYNAME, shown.levelId)
            if (shown.includesDescription) {
                text += "\n" + Messages.catalog(CatalogMessageKey.LEVEL_DESCRIPTION, shown.levelId)
            }
            labels += label(ctx, text, requireNotNull(layout.building(shown.levelId)))
        }
    }

    private fun label(ctx: MapRenderContext, text: String, box: MapBuildingBox): Label {
        ctx.glyphs.setText(ctx.font, text, ctx.colors { map.text }, WRAP, Align.left, true)
        val width = ctx.glyphs.width + 2 * PADDING
        val height = ctx.glyphs.height + 2 * PADDING
        val anchor = hud.uiBounds(box.bounds)
        val x = (anchor.x + (anchor.width - width) / 2f).coerceIn(0f, GameConfig.virtualWidth - width)
        val above = anchor.y + anchor.height + LIFT
        // Below the building when the top of the screen leaves no room above it.
        val y = if (above + height <= GameConfig.virtualHeight) above else anchor.y - height - PADDING
        return Label(text, x, y.coerceAtLeast(0f), width, height)
    }

    override fun drawFill(ctx: MapRenderContext) {
        ctx.shapeRenderer.color = ctx.colors { map.panel }
        for (label in labels) ctx.shapeRenderer.rect(label.x, label.y, label.width, label.height)
    }

    override fun drawText(ctx: MapRenderContext) {
        ctx.font.color = ctx.colors { map.text }
        for (label in labels) {
            ctx.font.draw(
                ctx.spriteBatch,
                label.text,
                label.x + PADDING,
                label.y + label.height - PADDING,
                label.width - 2 * PADDING,
                Align.left,
                true
            )
        }
    }

    private companion object {
        const val WRAP = 300f
        const val PADDING = 8f
        /** Clears the stars and the marker above the building. */
        const val LIFT = 48f
    }
}
