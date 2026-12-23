package com.faultory.core.screens.factorymap

import com.badlogic.gdx.graphics.Color

internal object MapPalette {
    val clear = Color(0.06f, 0.07f, 0.09f, 1f)
    val belt = Color(0.22f, 0.24f, 0.27f, 1f)
    val beltEdge = Color(0.55f, 0.57f, 0.60f, 1f)
    val roofs = listOf(
        Color(0.72f, 0.31f, 0.24f, 1f),
        Color(0.24f, 0.52f, 0.64f, 1f),
        Color(0.46f, 0.58f, 0.28f, 1f),
        Color(0.76f, 0.56f, 0.22f, 1f)
    )
    val ridge = Color(1f, 1f, 1f, 0.22f)
    val wall = Color(0.79f, 0.72f, 0.60f, 1f)
    val door = Color(0.30f, 0.22f, 0.18f, 1f)
    val window = Color(0.45f, 0.72f, 0.86f, 1f)
    val unplaced = Color(0.33f, 0.38f, 0.46f, 1f)
    val brighten = Color(1f, 1f, 1f, 0.18f)
    val sign = Color(0.12f, 0.13f, 0.16f, 1f)
    val signMark = Color(0.96f, 0.93f, 0.84f, 1f)
    val progressSign = Color(0.95f, 0.66f, 0.18f, 1f)
    val starEarned = Color(1f, 0.84f, 0.24f, 1f)
    val starEmpty = Color(0.45f, 0.46f, 0.52f, 1f)
    val highlight = Color(1f, 0.98f, 0.90f, 1f)
    val recommended = Color(1f, 0.80f, 0.20f, 1f)
    val panel = Color(0.11f, 0.13f, 0.17f, 0.96f)
    val panelBorder = Color(0.55f, 0.61f, 0.66f, 1f)
    val button = Color(0.20f, 0.46f, 0.52f, 1f)
    val buttonDisabled = Color(0.24f, 0.25f, 0.28f, 1f)
    val text = Color(0.94f, 0.95f, 0.96f, 1f)
    val textMuted = Color(0.72f, 0.76f, 0.82f, 1f)
    val textDisabled = Color(0.52f, 0.54f, 0.58f, 1f)
    val textHint = Color(1f, 0.78f, 0.46f, 1f)
}
