package com.faultory.core.screens.factorymap

import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector2
import com.faultory.core.config.GameConfig
import com.faultory.core.screens.worldview.CameraRig
import com.faultory.core.screens.worldview.CameraShot
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility

enum class MapControl { LANGUAGE, HINTS, REPLAY_TUTORIAL }

/**
 * The map's interface in screen space: the fixed buttons, the confirmation and the card beside its
 * building. Renderers draw from it and input hit-tests it, so what shows is what clicks.
 */
class MapHud(
    private val controller: FactoryMapController,
    private val layout: MapLayout,
    private val camera: CameraRig,
    private val visibility: ChromeVisibility,
    private val cardText: (OpenCard) -> CardText?,
    private val textHeight: (String, Float) -> Float
) {
    /** True from a card opening until the camera has made room for it. */
    private var needsRoom = false
    /** Where the opening click landed on the building; null to zoom about its middle. */
    private var clickedUi: Vector2? = null

    fun controlAt(uiX: Float, uiY: Float): MapControl? {
        if (!visibility.isVisible(ChromeElement.MAP_CONTROLS)) return null
        return MapControl.entries.firstOrNull { controlBounds(it).contains(uiX, uiY) }
    }

    /** The building or prop [card] belongs to, on screen. */
    private fun anchorOf(card: OpenCard): Rectangle? {
        val world = when (card) {
            is OpenCard.Level -> layout.building(card.levelId)?.bounds
            is OpenCard.Text -> layout.drawOrder.filterIsInstance<MapDrawItem.Prop>()
                .firstOrNull { it.box.propId == card.propId }?.bounds

            is OpenCard.ActorText -> card.bounds
        } ?: return null
        return uiBounds(world)
    }

    /** [world] as it shows on the virtual screen now. */
    fun uiBounds(world: Rectangle): Rectangle = Rectangle(
        camera.uiX(world.x),
        camera.uiY(world.y),
        world.width * camera.zoom,
        world.height * camera.zoom
    )

    /** The open card where it shows, or null while there is none or no room for it. */
    fun placedCard(): PlacedCard? {
        val card = controller.openCard ?: return null
        val anchor = anchorOf(card) ?: return null
        val cardLayout = MapCardLayout.of(cardText(card) ?: return null, textHeight)
        val bounds = CardPlacement.place(
            anchor,
            cardLayout.width,
            cardLayout.height,
            GameConfig.virtualWidth,
            GameConfig.virtualHeight
        ) ?: return null
        return PlacedCard(cardLayout, bounds)
    }

    /** A card opened at the pointer or, from the keyboard, at its building's middle. */
    fun cardOpened(pointerUiX: Float?, pointerUiY: Float?) {
        val anchor = controller.openCard?.let(::anchorOf) ?: return
        needsRoom = true
        val overAnchor = pointerUiX != null && pointerUiY != null && anchor.contains(pointerUiX, pointerUiY)
        clickedUi = if (overAnchor) Vector2(requireNotNull(pointerUiX), requireNotNull(pointerUiY)) else null
    }

    /**
     * Zooms out, a step at a time, until a freshly opened card fits beside its building. Zooming
     * about the clicked point keeps the building under the pointer for a second click. Room is
     * judged only once a glide has landed: until then the building is not where it will be.
     */
    fun update() {
        if (!needsRoom || camera.isGliding || camera.zoom != camera.targetZoom) return
        val anchor = controller.openCard?.let(::anchorOf)
        if (anchor == null || placedCard() != null || camera.targetZoom == camera.zoomLadder.first()) {
            needsRoom = false
            return
        }
        camera.stepZoom(-1, clickedUi?.x ?: anchor.centerX(), clickedUi?.y ?: anchor.centerY())
    }

    /** Glides to [levelId]'s building when any of it is off screen. */
    fun follow(levelId: String) {
        val world = layout.building(levelId)?.bounds ?: return
        val shown = uiBounds(world)
        val onScreen = shown.x >= 0f && shown.y >= 0f &&
            shown.x + shown.width <= GameConfig.virtualWidth && shown.y + shown.height <= GameConfig.virtualHeight
        if (!onScreen) {
            camera.glideTo(CameraShot(world.centerX(), world.centerY(), camera.targetZoom, FOLLOW_SECONDS))
        }
    }

    companion object {
        private const val FOLLOW_SECONDS = 0.35f
        private const val BUTTON_HEIGHT = 40f
        private const val BUTTON_GAP = 12f
        private const val LANGUAGE_WIDTH = 96f
        private const val HINTS_WIDTH = 200f
        private const val REPLAY_WIDTH = 220f
        private const val RIGHT_INSET = 36f
        private const val TOP_INSET = 40f

        private val languageBounds = Rectangle(
            GameConfig.virtualWidth - RIGHT_INSET - LANGUAGE_WIDTH,
            GameConfig.virtualHeight - TOP_INSET - BUTTON_HEIGHT,
            LANGUAGE_WIDTH,
            BUTTON_HEIGHT
        )
        private val hintsBounds = leftOf(languageBounds, HINTS_WIDTH)
        private val replayBounds = leftOf(hintsBounds, REPLAY_WIDTH)

        private const val DIALOG_WIDTH = 560f
        private const val DIALOG_HEIGHT = 180f
        private const val DIALOG_PADDING = 32f
        private const val DIALOG_BUTTON_WIDTH = 200f

        /** The confirmation, centred on the screen, and its two buttons. */
        val dialogBounds = Rectangle(
            (GameConfig.virtualWidth - DIALOG_WIDTH) / 2f,
            (GameConfig.virtualHeight - DIALOG_HEIGHT) / 2f,
            DIALOG_WIDTH,
            DIALOG_HEIGHT
        )
        val confirmBounds = Rectangle(
            dialogBounds.x + DIALOG_PADDING,
            dialogBounds.y + DIALOG_PADDING,
            DIALOG_BUTTON_WIDTH,
            BUTTON_HEIGHT
        )
        val cancelBounds = Rectangle(
            dialogBounds.x + DIALOG_WIDTH - DIALOG_PADDING - DIALOG_BUTTON_WIDTH,
            dialogBounds.y + DIALOG_PADDING,
            DIALOG_BUTTON_WIDTH,
            BUTTON_HEIGHT
        )

        fun controlBounds(control: MapControl): Rectangle = when (control) {
            MapControl.LANGUAGE -> languageBounds
            MapControl.HINTS -> hintsBounds
            MapControl.REPLAY_TUTORIAL -> replayBounds
        }

        private fun leftOf(neighbour: Rectangle, width: Float) =
            Rectangle(neighbour.x - BUTTON_GAP - width, neighbour.y, width, neighbour.height)
    }
}
