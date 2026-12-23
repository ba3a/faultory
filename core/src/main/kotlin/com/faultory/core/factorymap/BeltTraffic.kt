package com.faultory.core.factorymap

import com.faultory.core.content.LevelDefinition
import com.faultory.core.save.GameSave
import com.faultory.core.save.ProductDeliveryStats
import com.faultory.core.scenery.PositionHash
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.core.shop.tilesThrough
import kotlin.math.floor

/**
 * One product riding a map belt. [x] and [y] are its centre in world tiles. The record is reused:
 * it is valid only until the next [FactoryMapScene.update].
 */
class BeltCargo : MapMover {
    var productId: String = ""
        internal set
    var faultReason: ProductFaultReason? = null
        internal set
    override var x: Float = 0f
        internal set
    override var y: Float = 0f
        internal set
    var heading: Orientation = Orientation.SOUTH
        internal set

    /** Stays with this item for as long as it rides, to key its animation. */
    var animationId: String = ""
        private set
    var faultAnimationId: String = ""
        private set
    private var beltId: String = ""
    private var number: Long = 0L

    internal fun identify(beltId: String, number: Long) {
        if (this.beltId == beltId && this.number == number) return
        this.beltId = beltId
        this.number = number
        animationId = "map:cargo:$beltId:$number"
        faultAnimationId = "$animationId#fault"
    }
}

/**
 * The cargo of the map's belts. A belt runs when its supplier's last run delivered anything. The
 * delivered products ride round in an order hashed from the map's seed, the belt and the visit
 * number, so their mix is exact over one round, and they ride closer the nearer the run came to the supplier's three-star
 * threshold.
 */
internal class BeltTraffic(
    map: FactoryMap,
    levels: List<LevelDefinition>,
    saveOf: (String) -> GameSave?,
    visitNumber: Long
) {
    private class Kind(val productId: String, val faultReason: ProductFaultReason?)

    private class RunningBelt(
        val id: String,
        val tiles: List<TileCoordinate>,
        /** The way cargo travels on a one-tile belt, which has no next tile to show it. */
        val singleTileHeading: Orientation,
        val round: List<Kind>,
        /** Tiles from one item to the next; 1 is a full belt. */
        val spacing: Double
    )

    private val tilesPerSecond = map.beltTilesPerSecond.toDouble()
    private val belts: List<RunningBelt>
    private val runningIds: Set<String>
    private val pool = ArrayList<BeltCargo>()
    private val shown = ArrayList<BeltCargo>()
    private var travelled = 0.0
    private var heldIds: Set<String> = emptySet()

    /** Every item on every belt, far to near. */
    val cargo: List<BeltCargo> get() = shown

    init {
        val levelsById = levels.associateBy { it.id }
        belts = map.belts.mapNotNull { belt ->
            val supplier = levelsById[belt.fromLevelId] ?: return@mapNotNull null
            if (supplier.id !in levelsById[belt.toLevelId]?.supplyingLevelIds.orEmpty()) return@mapNotNull null
            val stats = saveOf(supplier.id)?.lastCompletedRun?.productDeliveryStats.orEmpty()
            val round = roundOf(stats, map.seed, belt.id, visitNumber)
            val tiles = tilesThrough(belt.checkpoints)
            if (round.isEmpty() || tiles.isEmpty()) return@mapNotNull null
            val spacing = (supplier.starThresholds.threeStar.toDouble() / round.size).coerceAtLeast(1.0)
            val consumer = map.buildings.firstOrNull { it.levelId == belt.toLevelId }
            RunningBelt(belt.id, tiles, headingTowards(consumer?.area, tiles.first()), round, spacing)
        }
        runningIds = belts.mapTo(mutableSetOf()) { it.id }
        place()
    }

    /** A belt that does not run is still and empty. */
    fun isRunning(beltId: String): Boolean = beltId in runningIds && beltId !in heldIds

    /** Keeps these belts still and empty until a later call leaves them out. */
    fun hold(beltIds: Set<String>) {
        heldIds = beltIds
        place()
    }

    fun update(deltaSeconds: Float) {
        if (belts.isEmpty()) return
        travelled += deltaSeconds * tilesPerSecond
        place()
    }

    private fun place() {
        var count = 0
        for (beltIndex in belts.indices) {
            val belt = belts[beltIndex]
            if (belt.id in heldIds) continue
            // Item n entered the belt when it had travelled n spacings; negative ones fill it at the start.
            var number = floor(travelled / belt.spacing).toLong()
            var along = travelled - number * belt.spacing
            while (along < belt.tiles.size) {
                if (count == pool.size) pool += BeltCargo()
                put(pool[count++], belt, number, along.toFloat())
                number--
                along = travelled - number * belt.spacing
            }
        }
        shown.clear()
        for (index in 0 until count) shown += pool[index]
        shown.sortFarToNear()
    }

    /** [along] counts tiles from the belt's start edge; an item turns at the middle of a corner tile. */
    private fun put(item: BeltCargo, belt: RunningBelt, number: Long, along: Float) {
        val index = along.toInt().coerceAtMost(belt.tiles.lastIndex)
        val tile = belt.tiles[index]
        val offset = along - index - HALF_TILE
        val last = belt.tiles.lastIndex
        val from = if (offset < 0f && index > 0 || index == last) (index - 1).coerceAtLeast(0) else index
        val to = (from + 1).coerceAtMost(last)
        val heading = Orientation.between(belt.tiles[from], belt.tiles[to]) ?: belt.singleTileHeading
        val step = STEPS[heading.ordinal]
        val kind = belt.round[Math.floorMod(number, belt.round.size.toLong()).toInt()]
        item.identify(belt.id, number)
        item.productId = kind.productId
        item.faultReason = kind.faultReason
        item.x = tile.x + HALF_TILE + step.x * offset
        item.y = tile.y + HALF_TILE + step.y * offset
        item.heading = heading
    }

    private fun headingTowards(area: TileRect?, tile: TileCoordinate): Orientation = when {
        area == null || tile.x < area.x -> Orientation.EAST
        tile.x > area.maxX -> Orientation.WEST
        tile.y > area.maxY -> Orientation.SOUTH
        else -> Orientation.NORTH
    }

    private fun roundOf(
        stats: List<ProductDeliveryStats>,
        seed: Long,
        beltId: String,
        visitNumber: Long
    ): List<Kind> {
        val delivered = stats.flatMap { product ->
            List(product.goodCount) { Kind(product.productId, null) } +
                List(product.productionDefectCount) {
                    Kind(product.productId, ProductFaultReason.PRODUCTION_DEFECT)
                } +
                List(product.sabotageCount) { Kind(product.productId, ProductFaultReason.SABOTAGE) }
        }
        return delivered.indices
            .sortedBy { PositionHash.of(seed, beltId.hashCode(), it, visitNumber.toInt()) }
            .map(delivered::get)
    }

    private companion object {
        const val HALF_TILE = 0.5f
        /** [Orientation.step] builds a record on each call. */
        val STEPS = Orientation.entries.map(Orientation::step)
    }
}
