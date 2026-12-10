package com.faultory.editor.ui.inspector

/**
 * Where a sprite region lands inside a preview of a given size: scaled uniformly to fit, centred,
 * never distorted. Kept free of scene2d so the mapping is testable on its own.
 *
 * Everything here is in the preview actor's own local space, never its parent's or the stage's.
 * scene2d shifts a child's `x`/`y` into batch space only for the duration of `draw()` under a
 * non-transform parent, so a fit captured with the actor's position baked in disagrees with the
 * local coordinates a click listener reports. That mismatch once offset every authored socket by the
 * panel's on-screen position. Callers add the actor's position only at the moment they draw.
 */
class SpritePreviewFit(
    regionWidth: Int,
    regionHeight: Int,
    width: Float,
    height: Float,
) {
    /** Preview pixels per sprite pixel; 0 when there is nothing to fit or nowhere to fit it. */
    val scale: Float = when {
        regionWidth <= 0 || regionHeight <= 0 || width <= 0f || height <= 0f -> 0f
        else -> minOf(width / regionWidth, height / regionHeight)
    }

    val drawWidth: Float = regionWidth * scale
    val drawHeight: Float = regionHeight * scale

    /** The drawn sprite's bottom-left corner, in preview-local pixels. */
    val offsetX: Float = (width - drawWidth) / 2f
    val offsetY: Float = (height - drawHeight) / 2f

    val isEmpty: Boolean get() = scale <= 0f

    fun localX(spriteX: Float): Float = offsetX + spriteX * scale

    fun localY(spriteY: Float): Float = offsetY + spriteY * scale

    fun spriteX(localX: Float): Float = (localX - offsetX) / scale

    fun spriteY(localY: Float): Float = (localY - offsetY) / scale
}
