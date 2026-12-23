package com.faultory.core.screens.factorymap

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.shop.TileRect
import kotlin.math.abs

/** Something on the map the pointer can act on. */
sealed interface MapTarget {
    data class Level(val levelId: String) : MapTarget

    /** A prop with a text to show. */
    data class Prop(val propId: String) : MapTarget
}

/** A direction the arrow keys select in, in world axes: y grows upwards. */
enum class MapDirection(val dx: Int, val dy: Int) {
    LEFT(-1, 0),
    RIGHT(1, 0),
    UP(0, 1),
    DOWN(0, -1)
}

/** A level's building, in world units. [isUnplaced] marks a level the map authors no building for. */
data class MapBuildingBox(val levelId: String, val bounds: Rectangle, val isUnplaced: Boolean = false)

/** A prop, in world units. Only one with a [textId] can be clicked. */
data class MapPropBox(
    val propId: String,
    val bounds: Rectangle,
    val textId: String?,
    val fallbackColor: String,
    val skin: String
)

/** One thing in the depth-sorted pass. */
sealed interface MapDrawItem {
    val bounds: Rectangle

    data class Building(val box: MapBuildingBox, val skin: String?) : MapDrawItem {
        override val bounds: Rectangle get() = box.bounds
    }

    data class Prop(val box: MapPropBox) : MapDrawItem {
        override val bounds: Rectangle get() = box.bounds
    }
}

/**
 * Where everything on the map stands. A level without a building gets a plain rectangle in a row
 * along the lower edge of the grounds, drawn above whatever it overlaps, so every level stays
 * reachable however the map is authored.
 */
class MapLayout private constructor(
    /** One per level, in catalog order. */
    val buildings: List<MapBuildingBox>,
    /** Far to near: what comes later covers what came before. */
    val drawOrder: List<MapDrawItem>
) {
    private val buildingsById = buildings.associateBy { it.levelId }

    val unplacedLevelIds: List<String> get() = buildings.filter { it.isUnplaced }.map { it.levelId }

    fun building(levelId: String): MapBuildingBox? = buildingsById[levelId]

    /** The topmost clickable thing at world point ([x], [y]); null over empty ground. */
    fun hitTest(x: Float, y: Float): MapTarget? {
        for (index in drawOrder.indices.reversed()) {
            val item = drawOrder[index]
            if (!item.bounds.contains(x, y)) continue
            when (item) {
                is MapDrawItem.Building -> return MapTarget.Level(item.box.levelId)
                is MapDrawItem.Prop -> if (item.box.textId != null) return MapTarget.Prop(item.box.propId)
            }
        }
        return null
    }

    /**
     * The nearest building from [levelId] towards [direction], counting sideways distance double so
     * a building straight ahead wins over a closer diagonal one; null when none lies that way.
     */
    fun neighbour(levelId: String, direction: MapDirection): String? {
        val from = building(levelId)?.bounds ?: return null
        var best: String? = null
        var bestScore = Float.MAX_VALUE
        for (candidate in buildings) {
            val dx = candidate.bounds.centerX() - from.centerX()
            val dy = candidate.bounds.centerY() - from.centerY()
            val along = dx * direction.dx + dy * direction.dy
            if (candidate.levelId == levelId || along <= 0f) continue
            val across = abs(dx * direction.dy) + abs(dy * direction.dx)
            val score = along + SIDEWAYS_COST * across
            if (score < bestScore) {
                best = candidate.levelId
                bestScore = score
            }
        }
        return best
    }

    companion object {
        private const val TILE = GameConfig.tileSize
        private const val SIDEWAYS_COST = 2f
        private const val UNPLACED_WIDTH = 5
        private const val UNPLACED_HEIGHT = 3
        private const val UNPLACED_GAP = 1

        fun of(map: FactoryMap, levelIds: List<String>): MapLayout {
            val authored = map.buildings.associateBy { it.levelId }
            val placed = levelIds.mapNotNull { id ->
                authored[id]?.let { building ->
                    MapDrawItem.Building(MapBuildingBox(id, world(building.area)), building.skin)
                }
            }
            val unplaced = levelIds.filterNot { it in authored }.mapIndexed { index, id ->
                MapDrawItem.Building(
                    MapBuildingBox(id, unplacedBounds(map.grounds, index), isUnplaced = true),
                    skin = null
                )
            }
            val props = map.props.map { prop ->
                MapDrawItem.Prop(
                    MapPropBox(
                        propId = prop.id,
                        bounds = Rectangle(
                            prop.position.x * TILE,
                            prop.position.y * TILE,
                            prop.size.width * TILE,
                            prop.size.height * TILE
                        ),
                        textId = prop.textId,
                        fallbackColor = prop.fallbackColor,
                        skin = prop.skin
                    )
                )
            }
            val sorted = (placed + props).sortedWith(
                compareByDescending<MapDrawItem> { it.bounds.y }.thenBy { it.bounds.x }
            )
            val boxes = (placed + unplaced).map { it.box }.associateBy { it.levelId }
            return MapLayout(levelIds.mapNotNull(boxes::get), sorted + unplaced)
        }

        private fun world(area: TileRect) =
            Rectangle(area.x * TILE, area.y * TILE, area.width * TILE, area.height * TILE)

        /** Left to right along the lower edge, wrapping to a row above when the grounds run out. */
        private fun unplacedBounds(grounds: TileRect, index: Int): Rectangle {
            val step = UNPLACED_WIDTH + UNPLACED_GAP
            val perRow = ((grounds.width - UNPLACED_GAP) / step).coerceAtLeast(1)
            val x = grounds.x + UNPLACED_GAP + index % perRow * step
            val y = grounds.y + UNPLACED_GAP + index / perRow * (UNPLACED_HEIGHT + UNPLACED_GAP)
            return world(TileRect(x, y, UNPLACED_WIDTH, UNPLACED_HEIGHT))
        }
    }
}

internal fun Rectangle.centerX(): Float = x + width / 2f

internal fun Rectangle.centerY(): Float = y + height / 2f
