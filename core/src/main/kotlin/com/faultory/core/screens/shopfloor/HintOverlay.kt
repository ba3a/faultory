package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.utils.UIUtils
import com.faultory.core.config.GameConfig
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.Messages
import com.faultory.core.screens.worldview.CameraRig
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.tutorial.ActiveHint
import com.faultory.core.tutorial.HintGesture
import com.faultory.core.tutorial.HintMark

/** The one part of a hint that takes a click. */
fun interface HintClicks {
    /** Silences the hint whose close button is at ([uiX], [uiY]); false lets the click through. */
    fun closeAt(uiX: Float, uiY: Float): Boolean

    companion object {
        val NONE = HintClicks { _, _ -> false }
    }
}

/**
 * The hint on screen: turns the marks of an [ActiveHint] into virtual-screen places through the
 * camera, which it only reads. [HintRenderer] draws [layout]; the shop floor's input asks [closeAt].
 */
class HintOverlay(
    private val shopFloor: ShopFloor,
    private val bankPanel: BankPanel,
    private val camera: CameraRig,
    private val visibility: ChromeVisibility,
    private val textWidth: (String) -> Float,
    private val onClose: (hintId: String) -> Unit,
    private val isMac: Boolean = UIUtils.isMac
) : HintClicks {
    var layout: HintLayout? = null
        private set

    /** Drives the pulse, on the effective delta. */
    var animationSeconds = 0f
        private set

    private val playWindow = Rectangle(
        camera.bounds.x.windowMin,
        camera.bounds.y.windowMin,
        camera.bounds.x.windowSpan,
        camera.bounds.y.windowSpan
    )

    fun update(active: ActiveHint?, deltaSeconds: Float) {
        animationSeconds += deltaSeconds
        layout = active?.takeIf { visibility.isVisible(ChromeElement.HINTS) }?.let(::layoutOf)
    }

    override fun closeAt(uiX: Float, uiY: Float): Boolean {
        val shown = layout?.takeIf { visibility.isVisible(ChromeElement.HINTS) } ?: return false
        if (shown.line?.close?.contains(uiX, uiY) != true) return false
        onClose(shown.hintId)
        layout = null
        return true
    }

    private fun layoutOf(active: ActiveHint): HintLayout? {
        val text = Messages.catalog(CatalogMessageKey.HINT_TEXT, active.hint.id)
        val gesture = active.hint.gesture
        val content = HintLayout.Content(
            hintId = active.hint.id,
            step = active.step,
            gesture = gesture,
            text = text,
            textWidth = textWidth(text),
            showsControlClick = isMac && gesture == HintGesture.RIGHT_CLICK
        )
        return HintLayout.of(content, anchorsOf(active.marks), playWindow)
    }

    /** One group per target; free tiles are alternatives for one, so they share a group. */
    private fun anchorsOf(marks: List<HintMark>): List<List<HintAnchor>> {
        val tiles = marks.filterIsInstance<HintMark.Tile>()
            .map { worldAnchor(listOf(it.tile)) }
            .sortedBy { anchor -> distanceFromWindowCentre(anchor.bounds) }
        val others = marks.filterNot { it is HintMark.Tile }.mapNotNull(::anchorOf).map(::listOf)
        return listOf(tiles) + others
    }

    private fun anchorOf(mark: HintMark): HintAnchor? = when (mark) {
        is HintMark.Card -> bankPanel.entries.firstOrNull { it.key == mark.offer }?.let { HintAnchor(it.bounds) }
        is HintMark.Placed -> shopFloor.findObjectById(mark.objectId)
            ?.let { worldAnchor(shopFloor.occupiedTilesFor(it)) }

        is HintMark.Tile -> worldAnchor(listOf(mark.tile))
        HintMark.AutoAssignButton -> bankPanel.autoAssignBounds?.let(::HintAnchor)
        HintMark.QualityMeter -> HintAnchor(QualityMeter.bounds())
    }

    private fun worldAnchor(tiles: Collection<TileCoordinate>): HintAnchor {
        val grid = shopFloor.grid
        val left = camera.uiX(tiles.minOf(grid::worldXFor))
        val bottom = camera.uiY(tiles.minOf(grid::worldYFor))
        val right = camera.uiX(tiles.maxOf(grid::worldXFor) + GameConfig.tileSize)
        val top = camera.uiY(tiles.maxOf(grid::worldYFor) + GameConfig.tileSize)
        val bounds = Rectangle(left, bottom, right - left, top - bottom)
        val isShown = camera.bounds.windowContains((left + right) / 2f, (bottom + top) / 2f)
        return HintAnchor(bounds, isShown)
    }

    private fun distanceFromWindowCentre(bounds: Rectangle): Float = kotlin.math.hypot(
        bounds.x + bounds.width / 2f - camera.bounds.x.windowCenter,
        bounds.y + bounds.height / 2f - camera.bounds.y.windowCenter
    )
}
