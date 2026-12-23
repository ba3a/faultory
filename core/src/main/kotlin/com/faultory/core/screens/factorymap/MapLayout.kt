package com.faultory.core.screens.factorymap

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.unplacedAreas
import com.faultory.core.scenery.SceneryColor
import com.faultory.core.shop.TileRect
import kotlin.math.abs

/** Something on the map the pointer can act on. */
sealed interface MapTarget {
    data class Level(val levelId: String) : MapTarget

    /** A prop with a text to show. */
    data class Prop(val propId: String) : MapTarget

    /** An actor with a text to show, where it stood when pointed at. */
    data class Actor(val actorId: String, val textId: String, val bounds: Rectangle) : MapTarget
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
) {
    /** [fallbackColor] parsed once; magenta when it is not a colour. */
    val colorRgba: Int = SceneryColor.parseOrNull(fallbackColor) ?: MISSING_COLOR

    private companion object {
        const val MISSING_COLOR = 0xFF00FFFF.toInt()
    }
}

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

    /**
     * Walks [drawOrder] with [others] sorted into it by their bottom edge. [others] must come far
     * to near; all of them stay below an unplaced level's rectangle.
     */
    inline fun <T> forEachFarToNear(
        others: List<T>,
        bottomOf: (T) -> Float,
        onOther: (T) -> Unit,
        onItem: (MapDrawItem) -> Unit
    ) {
        var next = 0
        for (item in drawOrder) {
            val isOnTop = item is MapDrawItem.Building && item.box.isUnplaced
            while (next < others.size && (isOnTop || bottomOf(others[next]) >= item.bounds.y)) {
                onOther(others[next++])
            }
            onItem(item)
        }
        while (next < others.size) onOther(others[next++])
    }

    /**
     * The topmost clickable thing at world point ([x], [y]); null over empty ground. A prop that
     * [isPropShown] denies is not there.
     */
    fun hitTest(x: Float, y: Float, isPropShown: (String) -> Boolean = { true }): MapTarget? {
        for (index in drawOrder.indices.reversed()) {
            val item = drawOrder[index]
            if (!item.bounds.contains(x, y)) continue
            when (item) {
                is MapDrawItem.Building -> return MapTarget.Level(item.box.levelId)
                is MapDrawItem.Prop -> if (item.box.textId != null && isPropShown(item.box.propId)) {
                    return MapTarget.Prop(item.box.propId)
                }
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

        fun of(map: FactoryMap, levelIds: List<String>): MapLayout {
            val authored = map.buildings.associateBy { it.levelId }
            val placed = levelIds.mapNotNull { id ->
                authored[id]?.let { building ->
                    MapDrawItem.Building(MapBuildingBox(id, world(building.area)), building.skin)
                }
            }
            val unplaced = map.unplacedAreas(levelIds).map { (id, area) ->
                MapDrawItem.Building(MapBuildingBox(id, world(area), isUnplaced = true), skin = null)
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
    }
}

internal fun Rectangle.centerX(): Float = x + width / 2f

internal fun Rectangle.centerY(): Float = y + height / 2f
