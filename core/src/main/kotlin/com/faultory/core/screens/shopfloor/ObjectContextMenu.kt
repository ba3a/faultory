package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.content.CostumeDefinition
import com.faultory.core.shop.PlacedShopObjectKind

data class ObjectContextMenuState(
    val objectId: String,
    val kind: PlacedShopObjectKind,
    val bounds: Rectangle,
    val options: List<ObjectContextMenuOption>
)

data class ObjectContextMenuOption(
    val action: ObjectContextAction,
    val bounds: Rectangle,
    /** The costume that this option puts on. */
    val costume: CostumeDefinition? = null
)

enum class ObjectContextAction {
    ASSIGN_TO_MACHINE,
    ASSIGN_TO_QA,
    UPGRADE,
    PUT_ON_COSTUME,
    TAKE_OFF_COSTUME,
    REPAIR,
    SELL
}
