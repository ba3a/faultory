package com.faultory.editor.ui.shop

import com.faultory.core.scenery.SceneryContent
import com.faultory.core.scenery.SceneryLayout
import com.faultory.core.scenery.WallRing
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopGrid
import com.faultory.editor.model.shopSceneryExtent
import com.faultory.editor.ui.canvas.CanvasGround

/** The ground and walls of a shop, laid out from the same inputs as on the shop floor of the game. */
fun shopGround(blueprint: ShopBlueprint, content: SceneryContent): CanvasGround {
    val grid = ShopGrid(blueprint)
    val extent = shopSceneryExtent(blueprint)
    val openings = WallRing.openingsThrough(grid.floor, grid.orderedBeltPaths)
    return CanvasGround(SceneryLayout.build(blueprint.scenery, grid.floor, openings, content, extent), extent)
}
