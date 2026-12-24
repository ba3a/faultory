package com.faultory.core.screens.factorymap

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.utils.Align
import com.faultory.core.graphics.InterfaceActionResolver
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.i18n.LocaleManager
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.screens.worldview.RenderLayer
import com.faultory.core.theme.UiSlot

/** [text] wrapped to [area]'s width, hanging from its top edge. */
private fun MapRenderContext.drawWrapped(text: String, tint: Color, area: Rectangle, align: Int) {
    font.color = tint
    font.draw(spriteBatch, text, area.x, area.y + area.height, area.width, align, true)
}

private fun MapRenderContext.drawCentred(text: String, tint: Color, bounds: Rectangle) {
    glyphs.setText(font, text)
    font.color = tint
    font.draw(
        spriteBatch,
        text,
        bounds.x + (bounds.width - glyphs.width) / 2f,
        bounds.y + (bounds.height + glyphs.height) / 2f
    )
}

/** A panel of the map's interface. */
internal fun MapRenderContext.panel(area: Rectangle) {
    art.box(artPen, UiSlot.PANEL, area) {
        shapeRenderer.color = colors { map.panel }
        shapeRenderer.rect(area)
    }
}

private fun MapRenderContext.panelBorder(area: Rectangle) {
    art.outline(UiSlot.PANEL) {
        shapeRenderer.color = colors { map.panelBorder }
        shapeRenderer.rect(area)
    }
}

private fun MapRenderContext.button(
    area: Rectangle,
    fill: Color,
    action: String = SpriteAction.IDLE.id,
    mark: Color? = null
) {
    art.box(artPen, UiSlot.BUTTON, area, action, mark) {
        shapeRenderer.color = fill
        shapeRenderer.rect(area)
    }
}

/** The open card beside its building. */
class MapCardLayer(private val hud: MapHud) : RenderLayer<MapRenderContext> {
    private var card: PlacedCard? = null

    override fun prepare(ctx: MapRenderContext) {
        card = hud.placedCard()
    }

    override fun drawFill(ctx: MapRenderContext) {
        val shown = card ?: return
        ctx.panel(shown.bounds)
        for (button in shown.layout.buttons) {
            ctx.button(
                onScreen(shown, button),
                ctx.colors { if (button.isEnabled) map.button else map.buttonDisabled },
                InterfaceActionResolver.actionFor(isAvailable = button.isEnabled),
                mark = if (button.isEnabled) null else ctx.colors { map.buttonDisabled }
            )
        }
        shown.layout.stars?.let { stars ->
            val y = shown.bounds.y + shown.bounds.height - shown.layout.starsTop - MapCardLayout.STAR_ROW_HEIGHT / 2f
            ctx.starSlots(stars, shown.bounds.x + shown.bounds.width / 2f, y, STAR_RADIUS)
        }
    }

    override fun drawLine(ctx: MapRenderContext) {
        val shown = card ?: return
        ctx.panelBorder(shown.bounds)
    }

    override fun drawText(ctx: MapRenderContext) {
        val shown = card ?: return
        val area = Rectangle(shown.bounds.x + MapCardLayout.PADDING, shown.bounds.y, 0f, 0f)
        area.width = shown.bounds.width - 2 * MapCardLayout.PADDING
        for (line in shown.layout.lines) {
            val tint = when (line.style) {
                CardLineStyle.TITLE, CardLineStyle.BODY -> ctx.colors { map.text }
                CardLineStyle.SUBTITLE, CardLineStyle.LAST_RUN -> ctx.colors { map.mutedText }
                CardLineStyle.HINT -> ctx.colors { map.hintText }
            }
            area.height = shown.bounds.height - line.top
            ctx.drawWrapped(line.text, tint, area, Align.left)
        }
        for (button in shown.layout.buttons) {
            val tint = ctx.colors { if (button.isEnabled) map.text else map.disabledText }
            ctx.drawCentred(button.label, tint, onScreen(shown, button))
        }
    }

    private fun onScreen(card: PlacedCard, button: CardButton) = Rectangle(
        card.bounds.x + button.bounds.x,
        card.bounds.y + button.bounds.y,
        button.bounds.width,
        button.bounds.height
    )

    private companion object {
        const val STAR_RADIUS = 12f
    }
}

/** The language, hints and replay-tutorial buttons, and the note that the tutorial restarted. */
class MapControlsLayer(
    private val hintsEnabled: () -> Boolean,
    private val isTutorialReplayed: () -> Boolean
) : RenderLayer<MapRenderContext> {
    override fun drawFill(ctx: MapRenderContext) {
        MapControl.entries.forEach { ctx.button(MapHud.controlBounds(it), ctx.colors { map.panel }) }
    }

    override fun drawLine(ctx: MapRenderContext) {
        MapControl.entries.forEach { control ->
            ctx.art.outline(UiSlot.BUTTON) {
                ctx.shapeRenderer.color = ctx.colors { map.panelBorder }
                ctx.shapeRenderer.rect(MapHud.controlBounds(control))
            }
        }
    }

    override fun drawText(ctx: MapRenderContext) {
        for (control in MapControl.entries) {
            val label = when (control) {
                MapControl.LANGUAGE -> LocaleManager.currentLocale.toLanguageTag().uppercase()
                MapControl.HINTS -> Messages.text(
                    if (hintsEnabled()) UiMessageKey.FACTORY_MAP_HINTS_ON else UiMessageKey.FACTORY_MAP_HINTS_OFF
                )

                MapControl.REPLAY_TUTORIAL -> Messages.text(UiMessageKey.FACTORY_MAP_REPLAY_TUTORIAL)
            }
            ctx.drawCentred(label, ctx.colors { map.text }, MapHud.controlBounds(control))
        }
        if (isTutorialReplayed()) {
            val replay = MapHud.controlBounds(MapControl.REPLAY_TUTORIAL)
            ctx.drawWrapped(
                Messages.text(UiMessageKey.FACTORY_MAP_TUTORIAL_REPLAYED),
                ctx.colors { map.hintText },
                Rectangle(replay.x, replay.y - MESSAGE_DROP, replay.width, 0f),
                Align.center
            )
        }
    }

    private companion object {
        const val MESSAGE_DROP = 10f
    }
}

/** The question before a saved shift is discarded. */
class MapConfirmationLayer(private val controller: FactoryMapController) : RenderLayer<MapRenderContext> {
    override fun drawFill(ctx: MapRenderContext) {
        if (controller.confirmation == null) return
        ctx.panel(MapHud.dialogBounds)
        ctx.button(MapHud.confirmBounds, ctx.colors { map.button })
        ctx.button(MapHud.cancelBounds, ctx.colors { map.buttonDisabled })
    }

    override fun drawLine(ctx: MapRenderContext) {
        if (controller.confirmation == null) return
        ctx.panelBorder(MapHud.dialogBounds)
    }

    override fun drawText(ctx: MapRenderContext) {
        val pending = controller.confirmation ?: return
        val question = when (pending.kind) {
            ConfirmationKind.RESTART -> UiMessageKey.FACTORY_MAP_CONFIRM_RESTART
            ConfirmationKind.REPLAY -> UiMessageKey.FACTORY_MAP_CONFIRM_REPLAY
        }
        val dialog = MapHud.dialogBounds
        ctx.drawWrapped(
            Messages.text(question),
            ctx.colors { map.text },
            Rectangle(dialog.x + PADDING, dialog.y, dialog.width - 2 * PADDING, dialog.height - PADDING),
            Align.center
        )
        ctx.drawCentred(Messages.text(UiMessageKey.FACTORY_MAP_CONFIRM), ctx.colors { map.text }, MapHud.confirmBounds)
        ctx.drawCentred(Messages.text(UiMessageKey.FACTORY_MAP_CANCEL), ctx.colors { map.text }, MapHud.cancelBounds)
    }

    private companion object {
        const val PADDING = 32f
    }
}
