package com.faultory.editor.ui.inspector.animations

import com.faultory.core.graphics.ActionClip
import com.faultory.core.graphics.SkinDefinition
import com.faultory.core.graphics.SkinFrameResolver
import com.faultory.core.graphics.SkinSocketResolver
import com.faultory.core.graphics.SocketPoint
import com.faultory.core.shop.Orientation
import com.faultory.editor.graphics.RotoClipManifest
import com.faultory.editor.graphics.SkinConvention
import java.nio.file.Files
import java.nio.file.Path

/** Whether an animation row may edit its action's loop flag and frame duration. */
sealed interface TimingAccess {
    data object Editable : TimingAccess

    data object NoClip : TimingAccess

    data class ReadOnly(val reason: String) : TimingAccess
}

fun timingAccess(clip: ActionClip?, rawDir: Path, skinId: String, action: String): TimingAccess {
    val isRotoOwned = Orientation.entries.any {
        val directory = SkinConvention.orientationDirectory(rawDir, skinId, action, it)
        Files.isRegularFile(directory.resolve(RotoClipManifest.FILE_NAME))
    }
    return when {
        isRotoOwned -> TimingAccess.ReadOnly(
            "Timing comes from roto's ${RotoClipManifest.FILE_NAME}; syncSkin would overwrite an edit.",
        )
        clip == null -> TimingAccess.NoClip
        else -> TimingAccess.Editable
    }
}

/** What a field for an optional number above 0 holds. */
sealed interface NumberInput {
    /** [value] is null for an empty field. */
    data class Valid(val value: Float?) : NumberInput

    data object Invalid : NumberInput
}

fun parseNumberInput(text: String): NumberInput {
    if (text.isBlank()) return NumberInput.Valid(null)
    val value = text.trim().toFloatOrNull()?.takeIf { it > 0f && it.isFinite() }
    return if (value == null) NumberInput.Invalid else NumberInput.Valid(value)
}

/** What a placed socket belongs to. */
enum class SocketScope(val label: String) {
    ACTION("This action"),
    SKIN("Whole skin"),
}

data class SocketMarker(val point: SocketPoint, val source: SocketScope)

/** The point the game would use for this cell's pose, and which scope it comes from. */
fun socketMarker(
    skin: SkinDefinition,
    action: String,
    orientation: Orientation,
    socketName: String,
    frameIndex: Int,
): SocketMarker? {
    val clip = skin.actions[action] ?: ActionClip(frames = emptyMap())
    val resolution = SkinFrameResolver.Resolution(clip = clip, action = action, orientation = orientation)
    val point = SkinSocketResolver.resolve(skin, resolution, socketName, frameIndex) ?: return null
    val actionOnly = skin.copy(sockets = emptyMap())
    val fromAction = SkinSocketResolver.resolve(actionOnly, resolution, socketName, frameIndex) != null
    return SocketMarker(point, if (fromAction) SocketScope.ACTION else SocketScope.SKIN)
}

fun holdsSocket(
    skin: SkinDefinition,
    scope: SocketScope,
    action: String,
    orientation: Orientation,
    socketName: String,
): Boolean = when (scope) {
    SocketScope.SKIN -> socketName in skin.sockets
    SocketScope.ACTION -> skin.actions[action]?.sockets?.get(socketName)
        ?.let { orientation in it.byOrientation || orientation in it.byFrame } == true
}
