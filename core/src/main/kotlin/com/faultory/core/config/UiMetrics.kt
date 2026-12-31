package com.faultory.core.config

object UiMetrics {
    const val windowWidth = 1600
    const val windowHeight = 900
    const val targetFps = 60
    const val machineDragMinimumMagnitudePx = 18f
    const val failureBlinkSeconds = 0.6f
    /** How stale the glow on assignment targets may get; each refresh searches paths. */
    const val assignmentGlowRefreshSeconds = 0.25f
    const val bankSectionPaddingX = 12f
    const val bankSectionPaddingY = 14f
    const val bankSectionGap = 12f
    /** The widest a card gets; a full section narrows its cards to fit. */
    const val bankCardWidth = 150f
    const val bankCardHeight = 108f
    const val bankCardGap = 6f
    const val bankCardTextInset = 8f
    const val bankWorkerSectionWidth = 434f
    /** Room kept right of the worker cards for a worker-section button. */
    const val bankWorkerButtonSlotWidth = 104f
    /** The counter items lie in one low row above the other cards, where the headers are without them. */
    const val bankCounterItemRowY = 126f
    const val bankCounterItemHeight = 30f
    const val bankCounterItemWidth = 250f
    const val bankCounterItemHeaderWidth = 96f
    /** How long the pointer rests on a bank card before its item card opens. */
    const val itemCardRestSeconds = 0.6f
    const val itemCardWidth = 460f
    const val itemCardPadding = 14f
    const val itemCardMargin = 8f
    const val itemCardIndent = 16f
    const val itemCardLineGap = 7f
    const val itemCardSectionGap = 14f
    const val hudButtonHeight = 40f
    const val hudButtonTopInset = 30f
    const val hudButtonRightInset = 32f
    const val hudButtonGap = 8f
    const val hudMenuButtonWidth = 100f
    const val hudPauseButtonWidth = 120f
    const val hudStartShiftButtonWidth = 180f
    const val hudLeft = 32f
    const val hudBarHeight = 12f
    const val hudGoalBarX = 300f
    const val hudGoalBarTopInset = 34f
    const val hudGoalBarWidth = 380f
    const val hudQualityMeterX = 860f
    const val hudQualityMeterTopInset = 14f
    const val hudQualityMeterWidth = 240f
    const val hudShiftBarTopInset = 38f
    /** The wave list and the wave banner, just below the HUD. */
    const val waveListWidth = 300f
    const val waveBannerWidth = 520f
    const val wavePanelPadding = 12f
    const val wavePanelMargin = 12f
    const val wavePanelRowGap = 6f
    const val completionModalWidth = 1000f
    const val completionModalHeight = 480f
    const val completionModalPadding = 32f
    /** From the left edge of the window: the middle of the stars, and the list of deliveries. */
    const val completionScoreX = 270f
    const val completionDeliveriesX = 550f
    const val completionStarGap = 110f
    const val completionModalButtonWidth = 240f
    const val completionModalButtonHeight = 52f
    const val completionModalButtonGap = 24f
    const val upgradeModalCardWidth = 220f
    const val upgradeModalCardHeight = 132f
    const val upgradeModalCardGap = 32f
    const val upgradeModalHorizontalPadding = 32f
    const val upgradeModalVerticalPadding = 32f
    const val upgradeModalTitleSpace = 64f
}
