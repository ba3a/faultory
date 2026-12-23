package com.faultory.editor.ui.map

import com.faultory.core.factorymap.MapProp
import com.faultory.core.shop.TileRect
import kotlin.math.ceil

/** The tiles a prop covers, part tiles included. */
val MapProp.area: TileRect
    get() = TileRect(position.x, position.y, ceil(size.width).toInt(), ceil(size.height).toInt())
