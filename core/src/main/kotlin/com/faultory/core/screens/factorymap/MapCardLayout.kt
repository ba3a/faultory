package com.faultory.core.screens.factorymap

import com.badlogic.gdx.math.Rectangle

enum class CardAction { PLAY, RESTART }

/** The strings one card shows, already in the player's language. */
data class CardText(
    val title: String,
    val subtitle: String? = null,
    val body: String? = null,
    /** Null on a card without stars. */
    val stars: Int? = null,
    val lastRun: String? = null,
    val hint: String? = null,
    val playLabel: String? = null,
    val isPlayEnabled: Boolean = true,
    val restartLabel: String? = null
)

enum class CardLineStyle { TITLE, SUBTITLE, BODY, LAST_RUN, HINT }

/** A block of text whose top edge is [top] units below the card's. */
data class CardLine(val text: String, val style: CardLineStyle, val top: Float)

/** A button, positioned from the card's lower-left corner. */
data class CardButton(val action: CardAction, val label: String, val isEnabled: Boolean, val bounds: Rectangle)

/** A card laid out at its own origin; [CardPlacement] decides where that goes. */
class MapCardLayout(
    val width: Float,
    val height: Float,
    val lines: List<CardLine>,
    val buttons: List<CardButton>,
    val stars: Int?,
    /** Top of the star row, below the card's top edge. */
    val starsTop: Float
) {
    companion object {
        const val WIDTH = 360f
        const val PADDING = 16f
        const val STAR_ROW_HEIGHT = 28f
        private const val GAP = 10f
        private const val BUTTON_HEIGHT = 40f
        private const val BUTTON_WIDTH = 154f

        /** [textHeight] measures a string wrapped to a width. */
        fun of(text: CardText, textHeight: (String, Float) -> Float): MapCardLayout {
            val inner = WIDTH - 2 * PADDING
            val lines = mutableListOf<CardLine>()
            var top = PADDING
            var starsTop = 0f
            fun add(value: String?, style: CardLineStyle) {
                if (value == null) return
                lines += CardLine(value, style, top)
                top += textHeight(value, inner) + GAP
            }
            add(text.title, CardLineStyle.TITLE)
            add(text.subtitle, CardLineStyle.SUBTITLE)
            add(text.body, CardLineStyle.BODY)
            if (text.stars != null) {
                starsTop = top
                top += STAR_ROW_HEIGHT + GAP
            }
            add(text.lastRun, CardLineStyle.LAST_RUN)
            val buttons = mutableListOf<CardButton>()
            if (text.playLabel != null) {
                val play = Rectangle(PADDING, PADDING, BUTTON_WIDTH, BUTTON_HEIGHT)
                buttons += CardButton(CardAction.PLAY, text.playLabel, text.isPlayEnabled, play)
                text.restartLabel?.let { label ->
                    val bounds = Rectangle(WIDTH - PADDING - BUTTON_WIDTH, PADDING, BUTTON_WIDTH, BUTTON_HEIGHT)
                    buttons += CardButton(CardAction.RESTART, label, true, bounds)
                }
                top += BUTTON_HEIGHT + GAP
            }
            // The reason a level is locked reads below its greyed button.
            add(text.hint, CardLineStyle.HINT)
            val height = top - GAP + PADDING
            text.hint?.let { hint ->
                val lift = textHeight(hint, inner) + GAP
                buttons.forEach { it.bounds.y += lift }
            }
            return MapCardLayout(WIDTH, height, lines, buttons, text.stars, starsTop)
        }
    }
}

/** A [MapCardLayout] at its place on the virtual screen. */
class PlacedCard(val layout: MapCardLayout, val bounds: Rectangle) {
    fun buttonAt(uiX: Float, uiY: Float): CardButton? =
        layout.buttons.firstOrNull { it.bounds.contains(uiX - bounds.x, uiY - bounds.y) }
}

/** Puts a card beside what it belongs to, never over it. */
object CardPlacement {
    private const val GAP = 12f

    /**
     * Where a [width] x [height] card goes on a [screenWidth] x [screenHeight] screen next to
     * [anchor]: right, left, above or below, whichever first fits. Null when none does.
     */
    fun place(
        anchor: Rectangle,
        width: Float,
        height: Float,
        screenWidth: Float,
        screenHeight: Float
    ): Rectangle? {
        val besideY = (anchor.y + anchor.height - height).coerceIn(0f, (screenHeight - height).coerceAtLeast(0f))
        val stackedX = anchor.x.coerceIn(0f, (screenWidth - width).coerceAtLeast(0f))
        val right = (anchor.x + anchor.width + GAP).coerceAtLeast(0f)
        val left = (anchor.x - GAP - width).coerceAtMost(screenWidth - width)
        val above = (anchor.y + anchor.height + GAP).coerceAtLeast(0f)
        val below = (anchor.y - GAP - height).coerceAtMost(screenHeight - height)
        return listOf(
            Rectangle(right, besideY, width, height),
            Rectangle(left, besideY, width, height),
            Rectangle(stackedX, above, width, height),
            Rectangle(stackedX, below, width, height)
        ).firstOrNull { card ->
            card.x >= 0f && card.y >= 0f && card.x + width <= screenWidth && card.y + height <= screenHeight
        }
    }
}
