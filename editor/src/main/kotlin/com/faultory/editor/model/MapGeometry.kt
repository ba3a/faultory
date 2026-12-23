package com.faultory.editor.model

import com.faultory.core.content.LevelCatalog
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapProp
import com.faultory.core.shop.TileRect
import com.faultory.core.shop.tilesThrough

fun TileRect.overlaps(other: TileRect): Boolean =
    x <= other.maxX && other.x <= maxX && y <= other.maxY && other.y <= maxY

/** Buildings start this many rows up, so that the paths drawn along the lower edge stay clear. */
private const val BUILDING_ROW = 8

/**
 * The first place for a building of [width] by [height] tiles, row by row from [BUILDING_ROW] up and
 * then below it, that lies inside the grounds and the camera limit, keeps one tile from every building and covers no
 * belt, route or prop; null when the grounds have none.
 */
fun FactoryMap.freeBuildingArea(width: Int, height: Int): TileRect? {
    val paths = (belts.map { it.checkpoints } + routes.map { it.path }).flatMap { tilesThrough(it) }
    val columns = grounds.x..grounds.maxX - width + 1
    val (upper, lower) = (grounds.y..grounds.maxY - height + 1).partition { it >= grounds.y + BUILDING_ROW }
    return (upper + lower).asSequence()
        .flatMap { y -> columns.asSequence().map { TileRect(it, y, width, height) } }
        .firstOrNull { area ->
            camera.limit.encloses(area) &&
                buildings.none { it.area.expandedBy(1).overlaps(area) } &&
                paths.none { it in area } &&
                props.none { it.covers(area) }
        }
}

private fun MapProp.covers(area: TileRect): Boolean =
    position.x < area.x + area.width && position.x + size.width > area.x &&
        position.y < area.y + area.height && position.y + size.height > area.y

/** Every supply link as supplier to consumer: the links that each need one belt on the map. */
fun LevelCatalog.supplyLinks(): List<Pair<String, String>> =
    levels.flatMap { level -> level.supplyingLevelIds.map { it to level.id } }
