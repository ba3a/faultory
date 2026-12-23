package com.faultory.editor.model

import com.faultory.core.screens.shopfloor.SHOP_PLAY_WINDOW
import com.faultory.core.screens.worldview.CameraBounds
import com.faultory.core.screens.worldview.CameraTuning
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.TileRect

/** The tiles that the camera of [blueprint]'s shop can show: what the game lays scenery over. */
fun shopSceneryExtent(blueprint: ShopBlueprint): TileRect =
    CameraBounds.of(blueprint.camera, SHOP_PLAY_WINDOW).sceneryExtent(CameraTuning.ZOOM_LADDER)
