package com.faultory.core.content

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Something that disturbs a level at an authored time of its shift clock. */
@Serializable
data class LevelWave(
    val id: String,
    val startSeconds: Float,
    /** How long before [startSeconds] the wave is announced. */
    val warningSeconds: Float = 10f,
    val content: WaveContent
)

@Serializable
sealed interface WaveContent {
    @Serializable
    @SerialName("visitors")
    data class Visitors(val groups: List<VisitorGroup>) : WaveContent

    /**
     * An update of the automatic machines, which stops them in [groupCount] groups, one after the
     * other, for [secondsPerGroup] each.
     */
    @Serializable
    @SerialName("machine-update")
    data class MachineUpdate(val groupCount: Int = 3, val secondsPerGroup: Float = 15f) : WaveContent
}

/** [count] visitors of the [VisitorDefinition] [kindId], through one door of the shop. */
@Serializable
data class VisitorGroup(
    val kindId: String,
    val count: Int = 1,
    val doorId: String
)
