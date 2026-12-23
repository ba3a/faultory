package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.screens.worldview.PlayWindow

/** The band between the bank panel and the HUD, where the shop floor shows through. */
val SHOP_PLAY_WINDOW = PlayWindow(
    minX = 0f,
    maxX = GameConfig.virtualWidth,
    minY = GameConfig.bankHeight,
    maxY = GameConfig.virtualHeight - GameConfig.hudHeight
)
