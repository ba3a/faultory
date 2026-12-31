package com.faultory.core.headless

import com.faultory.core.content.GameContent
import com.faultory.core.content.LevelWave
import com.faultory.core.content.VisitorCatalog
import com.faultory.core.content.VisitorDefinition
import com.faultory.core.content.VisitorGroup
import com.faultory.core.content.WaveContent
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.ShopDoor
import com.faultory.core.shop.TileCoordinate

internal const val GUEST_DOOR = "west"

/** The level [levelId] with [waves], the door [GUEST_DOOR] in its shop, and the visitor kind "guest". */
internal fun GameContent.withWaves(levelId: String, vararg waves: LevelWave): GameContent {
    val level = levelCatalog.levels.first { it.id == levelId }
    val blueprint = blueprintFor(level)
    val door = ShopDoor(GUEST_DOOR, TileCoordinate(blueprint.floor.x, blueprint.floor.maxY), Orientation.WEST)
    return copy(
        levelCatalog = levelCatalog.copy(
            levels = levelCatalog.levels.map { if (it.id == levelId) it.copy(waves = waves.toList()) else it }
        ),
        blueprintsByPath = blueprintsByPath + (level.shopAssetPath to blueprint.copy(doors = listOf(door))),
        visitorCatalog = VisitorCatalog(listOf(VisitorDefinition("guest", "cleaner-basic", visitSeconds = 15f)))
    )
}

internal fun guestWave(startSeconds: Float, count: Int = 1, id: String = "wave-1") = LevelWave(
    id = id,
    startSeconds = startSeconds,
    content = WaveContent.Visitors(listOf(VisitorGroup("guest", count, GUEST_DOOR)))
)
