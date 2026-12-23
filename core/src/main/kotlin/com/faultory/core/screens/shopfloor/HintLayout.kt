package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.tutorial.HintGesture
import com.faultory.core.tutorial.HintStep

/** Points at a target the play window does not show; [directionX]/[directionY] is a unit vector. */
data class HintArrow(val tipX: Float, val tipY: Float, val directionX: Float, val directionY: Float) {
    val bounds: Rectangle
        get() = Rectangle(
            tipX - directionX * LENGTH / 2f - LENGTH / 2f,
            tipY - directionY * LENGTH / 2f - LENGTH / 2f,
            LENGTH,
            LENGTH
        )

    companion object {
        const val LENGTH = 28f
    }
}

/** The Control key and the mouse that left-clicks while it is held. */
data class ControlClickIcon(val key: Rectangle, val mouse: Rectangle)

/** The mouse picture; [controlClick] is set where that is a second way to right-click. */
data class HintIcon(val gesture: HintGesture, val mouse: Rectangle, val controlClick: ControlClickIcon?) {
    val bounds: Rectangle
        get() = controlClick?.let { Rectangle(mouse).merge(it.key).merge(it.mouse) } ?: mouse
}

/** The hint's line in its box, with the button that silences the hint. */
data class HintLine(val box: Rectangle, val close: Rectangle, val text: String)

/** A target in virtual-screen units. [isShown] is false when it is off screen or under a band. */
data class HintAnchor(val bounds: Rectangle, val isShown: Boolean = true)

/** Where one hint draws this frame, in virtual-screen units. */
data class HintLayout(
    val hintId: String,
    val step: HintStep,
    val highlights: List<Rectangle>,
    val arrows: List<HintArrow>,
    val icon: HintIcon?,
    val line: HintLine?
) {
    /** What the layout needs to know about the hint besides its targets. */
    data class Content(
        val hintId: String,
        val step: HintStep,
        val gesture: HintGesture,
        val text: String,
        val textWidth: Float,
        val showsControlClick: Boolean
    )

    companion object {
        const val TEXT_INSET = 10f
        private const val LINE_HEIGHT = 30f
        private const val CLOSE_SIZE = 18f
        private const val GAP = 10f
        private const val MOUSE_WIDTH = 24f
        private const val MOUSE_HEIGHT = 34f
        private const val DRAG_MARK_WIDTH = 16f
        private const val KEY_WIDTH = 40f
        private const val KEY_HEIGHT = 22f
        private const val ALTERNATIVE_GAP = 18f
        private const val ARROW_INSET = 12f

        /**
         * [anchors] are the targets in the hint's order; those of one [List] are alternatives, such
         * as free tiles, and get one arrow only when none of them shows. [playWindow] is where the
         * world shows.
         */
        fun of(content: Content, anchors: List<List<HintAnchor>>, playWindow: Rectangle): HintLayout? {
            val highlights = mutableListOf<Rectangle>()
            val arrows = mutableListOf<HintArrow>()
            val targets = mutableListOf<Rectangle>()
            for (group in anchors.filter { it.isNotEmpty() }) {
                val shown = group.filter { it.isShown }.map { it.bounds }
                if (shown.isEmpty()) {
                    val arrow = arrowTowards(group.map { it.bounds }.minBy { distance(it, playWindow) }, playWindow)
                    arrows += arrow
                    targets += arrow.bounds
                } else {
                    highlights += shown
                    targets += shown
                }
            }
            if (targets.isEmpty()) return null

            val icon = content.takeIf { it.step >= HintStep.GESTURE && it.gesture != HintGesture.NONE }
                ?.let { iconBeside(it, targets) }
            val line = content.takeIf { it.step >= HintStep.LINE }
                ?.let { lineBeside(it, targets, listOfNotNull(icon?.bounds)) }
            return HintLayout(content.hintId, content.step, highlights, arrows, icon, line)
        }

        private fun arrowTowards(target: Rectangle, window: Rectangle): HintArrow {
            val x = target.x + target.width / 2f
            val y = target.y + target.height / 2f
            val tipX = x.coerceIn(window.x + ARROW_INSET, window.x + window.width - ARROW_INSET)
            val tipY = y.coerceIn(window.y + ARROW_INSET, window.y + window.height - ARROW_INSET)
            val dx = x - tipX
            val dy = y - tipY
            val length = kotlin.math.hypot(dx, dy)
            return HintArrow(tipX, tipY, dx / length, dy / length)
        }

        private fun distance(target: Rectangle, window: Rectangle): Float = kotlin.math.hypot(
            target.x + target.width / 2f - window.x - window.width / 2f,
            target.y + target.height / 2f - window.y - window.height / 2f
        )

        private fun iconBeside(content: Content, targets: List<Rectangle>): HintIcon {
            val controlWidth = if (content.showsControlClick) {
                ALTERNATIVE_GAP + KEY_WIDTH + GAP / 2f + MOUSE_WIDTH
            } else {
                0f
            }
            val dragWidth = if (content.gesture == HintGesture.DRAG) DRAG_MARK_WIDTH else 0f
            val width = MOUSE_WIDTH + dragWidth + controlWidth
            val area = place(width, MOUSE_HEIGHT, targets, emptyList()) { target ->
                val right = target.x + target.width + GAP
                val left = target.x - GAP - width
                val below = target.y - MOUSE_HEIGHT
                val above = target.y + target.height
                listOf(right to below, left to below, right to above, left to above)
            }
            val mouse = Rectangle(area.x, area.y, MOUSE_WIDTH, MOUSE_HEIGHT)
            val controlClick = if (content.showsControlClick) {
                val keyX = mouse.x + MOUSE_WIDTH + ALTERNATIVE_GAP
                ControlClickIcon(
                    key = Rectangle(keyX, area.y + (MOUSE_HEIGHT - KEY_HEIGHT) / 2f, KEY_WIDTH, KEY_HEIGHT),
                    mouse = Rectangle(keyX + KEY_WIDTH + GAP / 2f, area.y, MOUSE_WIDTH, MOUSE_HEIGHT)
                )
            } else {
                null
            }
            return HintIcon(content.gesture, mouse, controlClick)
        }

        private fun lineBeside(content: Content, targets: List<Rectangle>, taken: List<Rectangle>): HintLine {
            val width = TEXT_INSET + content.textWidth + GAP + CLOSE_SIZE + TEXT_INSET / 2f
            val box = place(width, LINE_HEIGHT, targets, taken) { target ->
                val centredX = target.x + (target.width - width) / 2f
                val centredY = target.y + (target.height - LINE_HEIGHT) / 2f
                listOf(
                    centredX to target.y + target.height + GAP,
                    centredX to target.y - GAP - LINE_HEIGHT,
                    target.x + target.width + GAP to centredY,
                    target.x - GAP - width to centredY
                )
            }
            val close = Rectangle(
                box.x + box.width - TEXT_INSET / 2f - CLOSE_SIZE,
                box.y + (LINE_HEIGHT - CLOSE_SIZE) / 2f,
                CLOSE_SIZE,
                CLOSE_SIZE
            )
            return HintLine(box, close, content.text)
        }

        /**
         * The first spot [around] a target, pulled onto the screen, that covers no target and nothing
         * [taken]; failing that, one that leaves the first target clear.
         */
        private fun place(
            width: Float,
            height: Float,
            targets: List<Rectangle>,
            taken: List<Rectangle>,
            around: (Rectangle) -> List<Pair<Float, Float>>
        ): Rectangle {
            val spots = targets.flatMap(around).map { (x, y) ->
                Rectangle(
                    x.coerceIn(0f, GameConfig.virtualWidth - width),
                    y.coerceIn(0f, GameConfig.virtualHeight - height),
                    width,
                    height
                )
            }
            return spots.firstOrNull { spot -> (targets + taken).none(spot::overlaps) }
                ?: spots.firstOrNull { !it.overlaps(targets.first()) }
                ?: spots.first()
        }
    }
}
