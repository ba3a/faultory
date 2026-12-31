package com.faultory.core.screens.shopfloor

import com.faultory.core.audio.SoundPlace
import com.faultory.core.config.GameConfig
import com.faultory.core.screens.worldview.CameraRig
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Hears the floor from where the camera looks: a sound sits where its source is on the screen. */
class FloorEar(private val camera: CameraRig) {
    /** [worldX] and [worldY] are the lower left corner of a tile. */
    fun placeOf(worldX: Float, worldY: Float): SoundPlace {
        val half = GameConfig.tileSize / 2f
        val x = fromCentre(camera.uiX(worldX + half), GameConfig.virtualWidth)
        val y = fromCentre(camera.uiY(worldY + half), GameConfig.virtualHeight)
        val beyondEdge = max(0f, max(abs(x), abs(y)) - 1f)
        val nearness = max(0f, 1f - beyondEdge / FADE_SCREENS)
        // From further out the floor is quieter. From closer in it is not louder, only fewer things sound.
        val height = min(1f, sqrt(camera.zoom))
        return SoundPlace(gain = nearness * height, pan = x.coerceIn(-1f, 1f) * PAN_WIDTH)
    }

    /** 0 in the middle of the screen, and 1 or -1 on its edges. */
    private fun fromCentre(ui: Float, size: Float): Float = (ui - size / 2f) / (size / 2f)

    private companion object {
        /** In half screens past the edge. */
        const val FADE_SCREENS = 0.75f

        /** Short of 1, which would leave one ear of a headphone empty. */
        const val PAN_WIDTH = 0.7f
    }
}
