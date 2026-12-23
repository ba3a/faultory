package com.faultory.core.screens.factorymap

import com.faultory.core.config.UiMetrics

/** A building's name label; [includesDescription] once the pointer has rested on it. */
data class MapLabel(val levelId: String, val includesDescription: Boolean)

/**
 * The hovered building and every level without a building are named. The building [card] belongs to
 * says it all on the card, so it gets no hover label; an unplaced one keeps its name.
 */
fun mapLabels(
    buildings: List<MapBuildingBox>,
    hoveredLevelId: String?,
    hoverSeconds: Float,
    card: OpenCard?
): List<MapLabel> {
    val carded = (card as? OpenCard.Level)?.levelId
    return buildings.mapNotNull { box ->
        val isHovered = box.levelId == hoveredLevelId && box.levelId != carded
        if (!box.isUnplaced && !isHovered) return@mapNotNull null
        MapLabel(box.levelId, isHovered && hoverSeconds >= UiMetrics.itemCardRestSeconds)
    }
}
