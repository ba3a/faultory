package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.config.UiMetrics
import com.faultory.core.content.LevelWave
import com.faultory.core.content.VisitorCatalog
import com.faultory.core.content.WaveContent
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility
import com.faultory.core.shop.ShopFloor

/** One text of a [WavePanel], wrapped at the panel's inner width; [top] is its upper edge. */
data class WavePanelRow(val text: String, val top: Float, val isTitle: Boolean = false)

data class WavePanel(val box: Rectangle, val rows: List<WavePanelRow>) {
    val textWidth: Float get() = box.width - 2 * UiMetrics.wavePanelPadding

    companion object {
        /** Just below the HUD. The first [titles] of [texts] are headings. */
        fun of(
            texts: List<String>,
            titles: Int,
            x: Float,
            width: Float,
            textHeight: (String, Float) -> Float
        ): WavePanel {
            val padding = UiMetrics.wavePanelPadding
            val boxTop = GameConfig.virtualHeight - GameConfig.hudHeight - UiMetrics.wavePanelMargin
            var top = boxTop - padding
            val rows = texts.mapIndexed { index, text ->
                WavePanelRow(text, top, isTitle = index < titles)
                    .also { top -= textHeight(text, width - 2 * padding) + UiMetrics.wavePanelRowGap }
            }
            val bottom = top + UiMetrics.wavePanelRowGap - padding
            return WavePanel(Rectangle(x, bottom, width, boxTop - bottom), rows)
        }
    }
}

/**
 * What the player is told of the waves: all of them in prep, and each one again from its
 * announcement to its start. A part that [visibility] hides is not there.
 */
class WaveNotices(
    waves: List<LevelWave>,
    private val visitorCatalog: VisitorCatalog,
    private val shopFloor: ShopFloor,
    private val shiftLifecycle: ShiftLifecycleController,
    private val visibility: ChromeVisibility,
    private val textHeight: (String, Float) -> Float
) {
    private val timetable = waves.filter(::isWorthNotice).sortedBy { it.startSeconds }

    /** The list of all waves, or null once the shift has started. */
    fun list(): WavePanel? {
        val isPrep = !shiftLifecycle.dayDirector.hasStarted && !shiftLifecycle.isShiftEnded
        if (!isPrep || timetable.isEmpty() || !visibility.isVisible(ChromeElement.WAVE_LIST)) return null
        val lines = timetable.map {
            Messages.format(UiMessageKey.WAVE_ENTRY, ShiftClock.time(it.startSeconds), describe(it))
        }
        return WavePanel.of(
            texts = listOf(Messages.text(UiMessageKey.WAVE_TITLE)) + lines,
            titles = 1,
            x = UiMetrics.wavePanelMargin,
            width = UiMetrics.waveListWidth,
            textHeight = textHeight
        )
    }

    /** The banner of the waves that are about to start, or null. */
    fun banner(): WavePanel? {
        if (!visibility.isVisible(ChromeElement.WAVE_BANNER)) return null
        val coming = announced().filter(::isWorthNotice)
        if (coming.isEmpty()) return null
        return WavePanel.of(
            texts = coming.map { Messages.format(UiMessageKey.WAVE_ANNOUNCED, describe(it)) },
            titles = coming.size,
            x = (GameConfig.virtualWidth - UiMetrics.waveBannerWidth) / 2f,
            width = UiMetrics.waveBannerWidth,
            textHeight = textHeight
        )
    }

    /** The doors that the waves about to start come through. */
    fun litDoorIds(): Set<String> {
        if (!visibility.isVisible(ChromeElement.DOOR_LIGHT)) return emptySet()
        return announced().flatMapTo(LinkedHashSet()) { wave -> arrivals(wave).map { it.doorId } }
    }

    private fun announced(): List<LevelWave> =
        if (shiftLifecycle.isShiftEnded) emptyList() else shopFloor.announcedWaves

    private fun arrivals(wave: LevelWave) = when (val content = wave.content) {
        is WaveContent.Visitors -> content.groups.filter { it.count > 0 }
        is WaveContent.MachineUpdate -> emptyList()
    }

    /** False for a wave that brings nobody, which the player need not know of. */
    private fun isWorthNotice(wave: LevelWave): Boolean =
        wave.content is WaveContent.MachineUpdate || arrivals(wave).isNotEmpty()

    /** The update, or who comes and how many; one kind through two doors is one entry. */
    private fun describe(wave: LevelWave): String = when (wave.content) {
        is WaveContent.MachineUpdate -> Messages.text(UiMessageKey.WAVE_UPDATE)
        is WaveContent.Visitors -> arrivals(wave).groupBy { it.kindId }.entries.joinToString { (kindId, groups) ->
            Messages.format(UiMessageKey.WAVE_GROUP, nameOf(kindId), groups.sumOf { it.count })
        }
    }

    private fun nameOf(kindId: String): String =
        visitorCatalog.visitors.firstOrNull { it.id == kindId }
            ?.let { Messages.catalog(CatalogMessageKey.WORKER_DISPLAYNAME, it.workerId) }
            ?: kindId
}
