package com.faultory.core.screens.menu

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig

/** A line of a page with the top edges of its texts in screen space. */
data class PlacedMenuLine(val line: MenuLine, val x: Float, val top: Float, val width: Float) {
    val detailX: Float get() = x + MenuLayout.KEY_COLUMN_WIDTH
    val detailWidth: Float get() = width - MenuLayout.KEY_COLUMN_WIDTH
}

/** A page centred on the virtual screen. The renderer draws from it and input hit-tests it. */
class MenuLayout(
    val panel: Rectangle,
    val titleTop: Float,
    val lines: List<PlacedMenuLine>,
    val items: List<Rectangle>
) {
    companion object {
        const val KEY_COLUMN_WIDTH = 270f
        const val ITEM_PADDING = 18f
        private const val PADDING = 32f
        private const val TITLE_SPACE = 48f
        private const val LINE_GAP = 10f
        private const val SECTION_GAP = 14f
        private const val ITEM_HEIGHT = 44f
        private const val ITEM_GAP = 10f
        private const val BUTTONS_WIDTH = 520f
        private const val TEXT_WIDTH = 920f

        /** [textHeight] measures a string wrapped to a width. */
        fun of(page: MenuPage, textHeight: (String, Float) -> Float): MenuLayout {
            val lines = page.lines()
            val width = if (lines.isEmpty()) BUTTONS_WIDTH else TEXT_WIDTH
            val inner = width - 2 * PADDING
            val heights = lines.map { line ->
                if (line.detail == null) {
                    textHeight(line.text, inner)
                } else {
                    maxOf(textHeight(line.text, KEY_COLUMN_WIDTH), textHeight(line.detail, inner - KEY_COLUMN_WIDTH))
                }
            }
            val linesHeight = if (lines.isEmpty()) 0f else heights.sum() + lines.size * LINE_GAP + SECTION_GAP
            val itemsHeight = page.items.size * (ITEM_HEIGHT + ITEM_GAP) - ITEM_GAP
            val height = 2 * PADDING + TITLE_SPACE + linesHeight + itemsHeight
            val panel = Rectangle(
                (GameConfig.virtualWidth - width) / 2f,
                (GameConfig.virtualHeight - height) / 2f,
                width,
                height
            )

            val x = panel.x + PADDING
            val titleTop = panel.y + height - PADDING
            var top = titleTop - TITLE_SPACE
            val placedLines = lines.mapIndexed { index, line ->
                PlacedMenuLine(line, x, top, inner).also { top -= heights[index] + LINE_GAP }
            }
            if (lines.isNotEmpty()) top -= SECTION_GAP
            val items = List(page.items.size) { index ->
                Rectangle(x, top - ITEM_HEIGHT - index * (ITEM_HEIGHT + ITEM_GAP), inner, ITEM_HEIGHT)
            }
            return MenuLayout(panel, titleTop, placedLines, items)
        }
    }
}
