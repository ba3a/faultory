package com.faultory.core.screens.shopfloor

import com.faultory.core.shop.TileCoordinate

class HoverState {
    var hoveredTile: TileCoordinate? = null
    /**
     * The id, not the record: a hovered object is remembered across frames while the mouse rests,
     * and the renderer looks it up again so the highlight follows the live object and disappears
     * with it rather than outliving its removal from the floor.
     */
    var hoveredObjectId: String? = null
    var hoveredHudButton: HudButton? = null
    var hoveredCompletionAction: CompletionAction? = null

    fun clearForShiftEnd() {
        hoveredTile = null
        hoveredObjectId = null
        hoveredHudButton = null
    }

    fun reset() {
        hoveredTile = null
        hoveredObjectId = null
        hoveredHudButton = null
        hoveredCompletionAction = null
    }
}
