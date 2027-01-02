package com.faultory.core.shop

import kotlinx.serialization.Serializable

@Serializable
data class ShopBlueprint(
    val id: String,
    val qualityThresholdPercent: Float,
    val shiftLengthSeconds: Float,
    /**
     * The buildable floor, in absolute world tiles. The single source of the floor's extent:
     * [ShopGrid] and everything that asks it which tiles exist read this, never the screen layout
     * in [com.faultory.core.config.GameConfig].
     */
    val floor: TileRect = defaultFloor,
    /** Where the shop-floor camera rests and how far it may overscroll; see [CameraFraming]. */
    val camera: CameraFraming = defaultCamera,
    /** The ground in and around the shop and the walls that ring its floor; see [ScenerySpec]. */
    val scenery: ScenerySpec = ScenerySpec(),
    val conveyorBelts: List<ConveyorBelt>,
    val floorTuning: FloorTuning = FloorTuning.default(),
    /** Where the visitors of a wave come in and go out. */
    val doors: List<ShopDoor> = emptyList()
) {
    companion object {
        /** The 40x16 floor every shop had while its extent was derived from the screen layout:
         * the band between the bank and the HUD at the virtual resolution. */
        val defaultFloor = TileRect(x = 0, y = 4, width = 40, height = 16)

        /**
         * Rests on [defaultFloor], so at zoom 1 the window is locked to the framing the game always
         * had, and leaves a few tiles of overscroll beyond what the half-zoom window shows around it.
         */
        val defaultCamera = CameraFraming(
            rest = defaultFloor,
            limit = TileRect(x = -24, y = -8, width = 88, height = 40)
        )
    }
}

@Serializable
data class FloorTuning(
    val conveyorSpeedTilesPerSecond: Float = 2.5f,
    val machineInputBufferCap: Int = 5,
    val machineOutputQueueCap: Int = 3,
    val beltEnterDurationSeconds: Float = 0.3f,
    val beltRideDurationSeconds: Float = 0.4f,
    val beltExitDurationSeconds: Float = 0.3f,
    val wetTileBaseSeconds: Float = 6f,
    val wetTileJitterSeconds: Float = 2f,
    val wetTileSlipBaseChance: Float = 0.25f,
    val wetTileSlipJitterChance: Float = 0.1f,
    val unitFallSeconds: Float = 0.4f,
    val unitLyingBaseSeconds: Float = 1.4f,
    val unitLyingJitterSeconds: Float = 0.6f,
    val unitStandingSeconds: Float = 0.4f,
    val destroyProductSeconds: Float = 1.0f,
    /** The part of the money invested in a unit that selling it pays back once the shift has started. */
    val shiftRefundShare: Float = 0.5f,
    /** The part of its catalog price that the repair of a broken machine costs. */
    val repairPriceShare: Float = 0.3f,
    val repairSeconds: Float = 5f,
    /** How often a belt carries off somebody who steps onto it, if it may at all. */
    val beltCarryChance: Float = 0.5f,
    /** How many of its usual working times a machine is busy with a person who goes through it. */
    val machinePassFactor: Float = 2f,
    /** The share by which that time varies, up or down. */
    val machinePassJitterShare: Float = 0.2f
) {
    companion object {
        /** The baseline tuning every shop had before this became authorable - cheap to construct
         * for a shop JSON that omits the block, an editor "new shop" scaffold, or a future
         * in-game settings reset. */
        fun default(): FloorTuning = FloorTuning()
    }
}

/** A door in the wall on the [side] of the floor's edge tile [tile]. */
@Serializable
data class ShopDoor(
    val id: String,
    val tile: TileCoordinate,
    val side: Orientation
)

@Serializable
data class ConveyorBelt(
    val id: String,
    val checkpoints: List<TileCoordinate>,
    val skin: String? = null
)
