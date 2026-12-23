package com.faultory.editor.model

import com.faultory.core.content.LevelCatalog
import com.faultory.core.shop.TileRect

fun TileRect.overlaps(other: TileRect): Boolean =
    x <= other.maxX && other.x <= maxX && y <= other.maxY && other.y <= maxY

/** Every supply link as supplier to consumer: the links that each need one belt on the map. */
fun LevelCatalog.supplyLinks(): List<Pair<String, String>> =
    levels.flatMap { level -> level.supplyingLevelIds.map { it to level.id } }
