package com.faultory.core.screens.factorymap

import com.badlogic.gdx.Input
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.controls.ControlAction
import com.faultory.core.controls.KeyBindings
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility

/** What the map asks of the screen around it. */
interface MapActions {
    /** Opens the level as its save stands: a new shift, or the unfinished one. */
    fun openLevel(levelId: String)

    /** Starts a new run of the level, keeping its stars and last run, and opens it. */
    fun restartLevel(levelId: String)

    /** Brings the level's building on screen. */
    fun followLevel(levelId: String)

    /** A card was just opened and needs room next to what it belongs to. */
    fun cardOpened()

    /** Something on the map was clicked. */
    fun clicked(target: MapTarget)
}

/** What the card and the signs of one level show. */
data class LevelCard(
    val levelId: String,
    val isLocked: Boolean,
    val isRecommended: Boolean,
    val stars: Int,
    val lastRun: LastRun?,
    val hasUnfinishedShift: Boolean,
    /** The saved shift has ended, so playing it again starts a new run. */
    val isShiftFinished: Boolean,
    /** The level has a completed run, so its building works. */
    val isWorking: Boolean
)

data class LastRun(val goodProducts: Int, val qualityPercent: Float?)

sealed interface OpenCard {
    data class Level(val levelId: String) : OpenCard

    data class Text(val propId: String, val textId: String) : OpenCard

    /** An actor's text, beside where the actor stood when clicked. */
    data class ActorText(val textId: String, val bounds: Rectangle) : OpenCard
}

enum class ConfirmationKind { RESTART, REPLAY }

data class Confirmation(val levelId: String, val kind: ConfirmationKind)

/**
 * The map's selection, hover, card and confirmation, driven by pointer and keyboard. A single click
 * only ever selects, and a locked level never starts. No LibGDX objects, so it runs in tests.
 */
class FactoryMapController(
    private val layout: MapLayout,
    private val cards: Map<String, LevelCard>,
    /** The text of every clickable prop, by prop id. */
    private val propTextIds: Map<String, String> = emptyMap(),
    /** The building the camera opens on; where the keyboard starts from. */
    val focusLevelId: String?,
    private val actions: MapActions,
    private val visibility: ChromeVisibility,
    private val keys: KeyBindings
) {
    var selectedLevelId: String? = null
        private set
    var hovered: MapTarget? = null
        private set
    var hoverSeconds: Float = 0f
        private set
    var confirmation: Confirmation? = null
        private set
    private var card: OpenCard? = null

    /** Seconds since the map opened; times double-clicks and drives the pulse. */
    var clockSeconds: Float = 0f
        private set
    private var lastClick: MapTarget? = null
    private var lastClickSeconds = 0f

    /** Null while cards are hidden, so nothing waits on an unseen one. */
    val openCard: OpenCard? get() = card.takeIf { visibility.isVisible(ChromeElement.MAP_CARD) }

    fun levelCard(levelId: String): LevelCard? = cards[levelId]

    fun update(deltaSeconds: Float) {
        clockSeconds += deltaSeconds
        if (hovered != null) hoverSeconds += deltaSeconds
    }

    fun hover(target: MapTarget?) {
        if (target == hovered) return
        hovered = target
        hoverSeconds = 0f
    }

    /** A left click on [target], or on empty ground for null. */
    fun click(target: MapTarget?) {
        if (confirmation != null) return
        val isDouble = target != null && target == lastClick &&
            clockSeconds - lastClickSeconds <= DOUBLE_CLICK_SECONDS
        lastClick = target.takeUnless { isDouble }
        lastClickSeconds = clockSeconds
        target?.let(actions::clicked)
        when (target) {
            null -> closeCard()
            is MapTarget.Level -> {
                selectedLevelId = target.levelId
                if (isDouble) play(target.levelId) else open(OpenCard.Level(target.levelId))
            }

            is MapTarget.Prop -> propTextIds[target.propId]?.let { open(OpenCard.Text(target.propId, it)) }
            is MapTarget.Actor -> open(OpenCard.ActorText(target.textId, target.bounds))
        }
    }

    fun closeCard() {
        card = null
    }

    /** The card's Play or Continue. */
    fun play(levelId: String) {
        val level = cards[levelId] ?: return
        when {
            level.isLocked -> Unit
            level.isShiftFinished -> confirm(levelId, ConfirmationKind.REPLAY)
            else -> actions.openLevel(levelId)
        }
    }

    /** The card's Restart, offered for an unfinished shift. */
    fun restart(levelId: String) {
        val level = cards[levelId] ?: return
        if (!level.isLocked && level.hasUnfinishedShift) confirm(levelId, ConfirmationKind.RESTART)
    }

    fun accept() {
        val pending = confirmation ?: return
        confirmation = null
        actions.restartLevel(pending.levelId)
    }

    fun cancel() {
        confirmation = null
    }

    /** True when the key is the map's; the camera gets the rest. */
    fun keyDown(keycode: Int): Boolean {
        lastClick = null
        if (confirmation != null) {
            when (keycode) {
                Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER -> accept()
                Input.Keys.ESCAPE -> cancel()
            }
            return true
        }
        ARROWS[keycode]?.let { direction ->
            select(direction)
            return true
        }
        when (keycode) {
            Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER -> pressEnter()
            Input.Keys.ESCAPE -> if (openCard == null) return false else closeCard()
            keys.keyOf(ControlAction.PAUSE) -> toggleCard()
            else -> return false
        }
        return true
    }

    private fun confirm(levelId: String, kind: ConfirmationKind) {
        // Hidden with the card: a capture run plays straight through, against its own save root.
        if (!visibility.isVisible(ChromeElement.MAP_CARD)) {
            actions.restartLevel(levelId)
            return
        }
        confirmation = Confirmation(levelId, kind)
    }

    private fun open(next: OpenCard) {
        card = next
        actions.cardOpened()
    }

    private fun select(direction: MapDirection) {
        val from = selectedLevelId
        val next = if (from == null) {
            focusLevelId ?: layout.buildings.firstOrNull()?.levelId
        } else {
            layout.neighbour(from, direction)
        } ?: return
        selectedLevelId = next
        closeCard()
        actions.followLevel(next)
    }

    /** The selected level, or the one the keyboard starts from. */
    private fun selectFocus(): String? {
        val levelId = selectedLevelId ?: focusLevelId ?: layout.buildings.firstOrNull()?.levelId ?: return null
        selectedLevelId = levelId
        return levelId
    }

    private fun pressEnter() {
        when (val current = openCard) {
            is OpenCard.Level -> play(current.levelId)
            is OpenCard.Text, is OpenCard.ActorText -> Unit
            null -> selectFocus()?.let { openLevelCard(it) }
        }
    }

    private fun toggleCard() {
        if (openCard != null) {
            closeCard()
        } else {
            selectFocus()?.let { openLevelCard(it) }
        }
    }

    private fun openLevelCard(levelId: String) {
        // Without a card to read there is nothing to open first, so the key plays.
        if (!visibility.isVisible(ChromeElement.MAP_CARD)) {
            play(levelId)
            return
        }
        actions.followLevel(levelId)
        open(OpenCard.Level(levelId))
    }

    private companion object {
        const val DOUBLE_CLICK_SECONDS = 0.35f
        val ARROWS = mapOf(
            Input.Keys.LEFT to MapDirection.LEFT,
            Input.Keys.RIGHT to MapDirection.RIGHT,
            Input.Keys.UP to MapDirection.UP,
            Input.Keys.DOWN to MapDirection.DOWN
        )
    }
}
