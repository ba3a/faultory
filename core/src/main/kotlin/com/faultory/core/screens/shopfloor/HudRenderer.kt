package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.config.UiMetrics
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.MachineType
import com.faultory.core.content.PurchaseOffer
import com.faultory.core.i18n.LocaleManager
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.ShopFloor

class HudRenderer(
    private val level: LevelDefinition,
    private val shopFloor: ShopFloor,
    private val catalogLookup: CatalogLookup,
    private val bankPanel: BankPanel,
    private val workerAssignment: WorkerAssignmentController,
    private val shiftLifecycle: ShiftLifecycleController,
    private val hoverState: HoverState
) : ShopFloorLayer {
    private var cachedSelectedItemText: String = ""
    private var selectedItemTextDirty: Boolean = true
    private var lastIsShiftEnded: Boolean = false
    private var lastAssignmentWorkerId: String? = null
    private var lastSelectedKey: PurchaseOffer? = null
    override fun drawFill(ctx: ShopFloorRenderContext) {
        val renderer = ctx.shapeRenderer
        renderer.color = HUD_BAND
        renderer.rect(
            0f,
            GameConfig.virtualHeight - GameConfig.hudHeight,
            GameConfig.virtualWidth,
            GameConfig.hudHeight
        )

        drawQualityMeter(renderer)

        for (button in visibleButtons(shiftLifecycle.dayDirector.hasStarted)) {
            val bounds = buttonBounds(button)
            renderer.color = fillColor(button)
            renderer.rect(bounds.x, bounds.y, bounds.width, bounds.height)
        }
    }

    private fun fillColor(button: HudButton): Color = when {
        hoverState.hoveredHudButton == button -> BUTTON_FILL_HOVERED
        button == HudButton.START_SHIFT -> BUTTON_FILL_START
        button == HudButton.PAUSE && shiftLifecycle.isPaused -> BUTTON_FILL_PAUSED
        else -> BUTTON_FILL_DEFAULT
    }

    private fun drawQualityMeter(renderer: ShapeRenderer) {
        val director = shiftLifecycle.dayDirector
        val bar = QualityMeter.bounds()
        renderer.color = METER_TRACK
        renderer.rect(bar.x, bar.y, bar.width, bar.height)
        renderer.color = if (director.meetsQuality) METER_PASSING else METER_FAILING
        renderer.rect(bar.x, bar.y, QualityMeter.fillWidth(director.qualityPercent), bar.height)
        renderer.color = METER_THRESHOLD
        renderer.rect(
            QualityMeter.thresholdX(director.qualityThresholdPercent) - METER_MARK_WIDTH / 2f,
            bar.y - METER_MARK_OVERHANG,
            METER_MARK_WIDTH,
            bar.height + METER_MARK_OVERHANG * 2f
        )
    }

    override fun drawLine(ctx: ShopFloorRenderContext) {
        val renderer = ctx.shapeRenderer
        for (button in visibleButtons(shiftLifecycle.dayDirector.hasStarted)) {
            val bounds = buttonBounds(button)
            renderer.color =
                if (hoverState.hoveredHudButton == button) BUTTON_BORDER_HOVERED else BUTTON_BORDER_DEFAULT
            renderer.rect(bounds.x, bounds.y, bounds.width, bounds.height)
        }
    }

    override fun drawText(ctx: ShopFloorRenderContext) {
        val batch = ctx.spriteBatch
        val font = ctx.font
        val titleLayout = ctx.titleLayout
        val hintLayout = ctx.hintLayout

        font.color = TITLE_TEXT
        titleLayout.setText(font, Messages.catalog(CatalogMessageKey.LEVEL_DISPLAYNAME, level.id))
        font.draw(batch, titleLayout, 32f, GameConfig.virtualHeight - 28f)

        font.color = ShopFloorPalette.TEXT_SECONDARY
        hintLayout.setText(font, statusText())
        font.draw(batch, hintLayout, 32f, GameConfig.virtualHeight - 52f)

        hintLayout.setText(
            font,
            Messages.format(
                UiMessageKey.HUD_PROGRESS,
                (shiftLifecycle.dayDirector.shiftProgress * 100f).toInt(),
                level.starThresholds.oneStar,
                level.starThresholds.twoStar,
                level.starThresholds.threeStar,
                resolvedSelectedItemText()
            )
        )
        font.draw(batch, hintLayout, 32f, GameConfig.virtualHeight - 76f)

        val meter = QualityMeter.bounds()
        hintLayout.setText(font, QualityMeter.label(shiftLifecycle.dayDirector.qualityPercent))
        font.draw(batch, hintLayout, meter.x + meter.width + METER_LABEL_GAP, meter.y + meter.height)

        phaseKey()?.let { key ->
            font.color = ShopFloorPalette.TEXT_HIGHLIGHT_GOLD
            hintLayout.setText(font, Messages.text(key))
            font.draw(batch, hintLayout, meter.x, meter.y - PHASE_LABEL_GAP)
        }

        for (button in visibleButtons(shiftLifecycle.dayDirector.hasStarted)) {
            val bounds = buttonBounds(button)
            font.color = if (hoverState.hoveredHudButton == button) {
                ShopFloorPalette.TEXT_HIGHLIGHT_GOLD
            } else {
                BUTTON_TEXT_DEFAULT
            }
            titleLayout.setText(font, buttonLabel(button))
            font.draw(batch, titleLayout, bounds.x + (bounds.width - titleLayout.width) / 2f, bounds.y + 26f)
        }
    }

    /** A level with target products names them, so the count is not mistaken for all good ones. */
    private fun statusText(): String {
        val director = shiftLifecycle.dayDirector
        val targets = level.targetProductIds
        return Messages.format(
            if (targets.isEmpty()) UiMessageKey.HUD_STATUS else UiMessageKey.HUD_STATUS_TARGETS,
            shopFloor.cash,
            director.countedProducts,
            director.deliveredFaultyProducts,
            director.earnedStars,
            targets.joinToString { Messages.catalog(CatalogMessageKey.PRODUCT_DISPLAYNAME, it) }
        )
    }

    private fun phaseKey(): UiMessageKey? = when {
        shiftLifecycle.isShiftEnded -> null
        shiftLifecycle.isPaused -> UiMessageKey.HUD_PHASE_PAUSED
        !shiftLifecycle.dayDirector.hasStarted -> UiMessageKey.HUD_PHASE_PREP
        else -> null
    }

    private fun buttonLabel(button: HudButton): String = when (button) {
        HudButton.BACK -> Messages.text(UiMessageKey.HUD_BACK_TO_FACTORY_MAP)
        HudButton.LANGUAGE -> LocaleManager.currentLocale.toLanguageTag().uppercase()
        HudButton.PAUSE ->
            Messages.text(if (shiftLifecycle.isPaused) UiMessageKey.HUD_RESUME else UiMessageKey.HUD_PAUSE)
        HudButton.START_SHIFT -> Messages.text(UiMessageKey.HUD_START_SHIFT)
    }

    private fun resolvedSelectedItemText(): String {
        val isShiftEnded = shiftLifecycle.isShiftEnded
        val assignmentWorkerId = workerAssignment.assignmentPendingWorkerId
        val selectedKey = bankPanel.selectedKey
        if (selectedItemTextDirty ||
            isShiftEnded != lastIsShiftEnded ||
            assignmentWorkerId != lastAssignmentWorkerId ||
            selectedKey != lastSelectedKey
        ) {
            selectedItemTextDirty = false
            lastIsShiftEnded = isShiftEnded
            lastAssignmentWorkerId = assignmentWorkerId
            lastSelectedKey = selectedKey
            cachedSelectedItemText = selectedItemText()
        }
        return cachedSelectedItemText
    }

    private fun selectedItemText(): String {
        if (shiftLifecycle.isShiftEnded) {
            return Messages.text(UiMessageKey.HUD_SHIFT_COMPLETE)
        }
        val assignmentWorker = workerAssignment.assignmentPendingWorkerId
            ?.let(shopFloor::findObjectById)
            ?.let {
                if (catalogLookup.workerProfilesById[it.catalogId] != null) {
                    Messages.catalog(CatalogMessageKey.WORKER_DISPLAYNAME, it.catalogId)
                } else {
                    Messages.text(UiMessageKey.HUD_WORKER_FALLBACK)
                }
            }
        if (assignmentWorker != null) {
            return Messages.format(UiMessageKey.HUD_ASSIGNING, assignmentWorker)
        }

        val entry = bankPanel.selectedEntry()
            ?: return Messages.text(UiMessageKey.HUD_HELP_DEFAULT)
        val displayName = when (entry.key.kind) {
            PlacedShopObjectKind.WORKER -> Messages.catalog(CatalogMessageKey.WORKER_DISPLAYNAME, entry.key.catalogId)
            PlacedShopObjectKind.MACHINE -> Messages.catalog(CatalogMessageKey.MACHINE_DISPLAYNAME, entry.key.catalogId)
        }
        return when (entry.key.kind) {
            PlacedShopObjectKind.WORKER -> Messages.format(UiMessageKey.HUD_HELP_WORKER, displayName)
            PlacedShopObjectKind.MACHINE -> {
                val machine = catalogLookup.machineSpecsById[entry.key.catalogId]
                if (machine?.type == MachineType.QA) {
                    Messages.format(UiMessageKey.HUD_HELP_QA, displayName)
                } else {
                    Messages.format(UiMessageKey.HUD_HELP_PRODUCER, displayName)
                }
            }
        }
    }

    companion object {
        fun visibleButtons(isShiftStarted: Boolean): List<HudButton> =
            if (isShiftStarted) RUNNING_BUTTONS else HudButton.entries

        /** Buttons sit in one row from the right edge, in [HudButton] order. */
        fun buttonBounds(button: HudButton): Rectangle {
            val buttonsToTheRight = HudButton.entries.take(button.ordinal)
            val offset = buttonsToTheRight.sumOf { (widthOf(it) + UiMetrics.hudButtonGap).toDouble() }.toFloat()
            return Rectangle(
                GameConfig.virtualWidth - UiMetrics.hudButtonRightInset - offset - widthOf(button),
                GameConfig.virtualHeight - UiMetrics.hudButtonTopInset - UiMetrics.hudButtonHeight,
                widthOf(button),
                UiMetrics.hudButtonHeight
            )
        }

        private fun widthOf(button: HudButton): Float = when (button) {
            HudButton.BACK -> UiMetrics.hudBackButtonWidth
            HudButton.LANGUAGE -> UiMetrics.hudLanguageButtonWidth
            HudButton.PAUSE -> UiMetrics.hudPauseButtonWidth
            HudButton.START_SHIFT -> UiMetrics.hudStartShiftButtonWidth
        }

        private val RUNNING_BUTTONS = HudButton.entries - HudButton.START_SHIFT

        private const val METER_LABEL_GAP = 12f
        private const val PHASE_LABEL_GAP = 8f
        private const val METER_MARK_WIDTH = 3f
        private const val METER_MARK_OVERHANG = 3f
        private val METER_TRACK = Color(0.22f, 0.26f, 0.30f, 1f)
        private val METER_PASSING = Color(0.27f, 0.62f, 0.41f, 1f)
        private val METER_FAILING = Color(0.72f, 0.29f, 0.27f, 1f)
        private val METER_THRESHOLD = Color(0.98f, 0.88f, 0.61f, 1f)
        private val HUD_BAND = Color(0.11f, 0.13f, 0.16f, 1f)
        private val BUTTON_FILL_HOVERED = Color(0.24f, 0.31f, 0.37f, 1f)
        private val BUTTON_FILL_DEFAULT = Color(0.16f, 0.20f, 0.24f, 1f)
        private val BUTTON_FILL_START = Color(0.19f, 0.43f, 0.29f, 1f)
        private val BUTTON_FILL_PAUSED = Color(0.45f, 0.36f, 0.16f, 1f)
        private val BUTTON_BORDER_HOVERED = Color(0.98f, 0.88f, 0.61f, 1f)
        private val BUTTON_BORDER_DEFAULT = Color(0.55f, 0.61f, 0.66f, 1f)
        private val TITLE_TEXT = Color(0.95f, 0.96f, 0.97f, 1f)
        private val BUTTON_TEXT_DEFAULT = Color(0.90f, 0.93f, 0.95f, 1f)
    }
}
