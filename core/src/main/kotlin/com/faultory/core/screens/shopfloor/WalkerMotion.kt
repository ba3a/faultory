package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.graphics.WorkerActionResolver
import com.faultory.core.shop.BeltRidePhase
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.TileCoordinate
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Where workers are drawn, and what they are drawn doing.
 *
 * The simulation learns only on arrival that a tile is taken, and then puts the worker back on the
 * tile it left; a new route cuts a step short the same way. Drawn as it is, that is a jump. So a
 * worker is drawn waiting while the tile ahead is taken, and walks any gap that is left. Looks only:
 * the simulation never reads this.
 */
class WalkerMotion(private val shopFloor: ShopFloor) {
    private class Walker(var tile: TileCoordinate, var drawnX: Float, var drawnY: Float) {
        var nextTile: TileCoordinate? = null
        var progress = 0f
        var isLastTile = false

        /** From where the simulation has the worker to where it is drawn. */
        var gapX = 0f
        var gapY = 0f
        var isWaiting = false
        var seatId: String? = null

        /** Which way it walks to close the gap, or null when it does not. */
        var closingHeading: Orientation? = null
    }

    private val walkersById = HashMap<String, Walker>()
    private val liveIds = HashSet<String>()

    /** Call once a frame, after the simulation has stepped and before anything is drawn. */
    fun advance(deltaSeconds: Float) {
        liveIds.clear()
        for (placedObject in shopFloor.placedObjects) {
            if (placedObject !is PlacedShopObject.Worker) continue
            liveIds += placedObject.id
            advance(placedObject, deltaSeconds)
        }
        walkersById.keys.retainAll(liveIds)
    }

    fun positionOf(worker: PlacedShopObject.Worker): RenderPosition {
        val position = simulatedPositionOf(worker)
        val walker = walkersById[worker.id] ?: return position
        if (walker.gapX == 0f && walker.gapY == 0f) return position
        return RenderPosition(position.worldX + walker.gapX, position.worldY + walker.gapY)
    }

    fun actionOf(worker: PlacedShopObject.Worker): String {
        val action = WorkerActionResolver.actionFor(
            worker,
            shopFloor.workerAnimationState(worker.id),
            pastimeOf(worker),
            shopFloor::interactionDefinitionFor
        )
        val walker = walkersById[worker.id] ?: return action
        return when {
            walker.isWaiting && walker.closingHeading == null && action in onFoot -> SpriteAction.IDLE.id
            walker.closingHeading == null || action !in standing -> action
            worker.carriedProductId != null -> SpriteAction.CARRY.id
            else -> SpriteAction.WALK.id
        }
    }

    private fun pastimeOf(worker: PlacedShopObject.Worker): SpriteAction = when {
        shopFloor.isSitting(worker.id) -> SpriteAction.SIT
        shopFloor.isWriting(worker.id) -> SpriteAction.WRITE
        shopFloor.isBreaking(worker.id) -> SpriteAction.BREAK
        shopFloor.isPetting(worker.id) -> SpriteAction.PET
        shopFloor.isTipsy(worker.id) -> SpriteAction.DRINK
        else -> SpriteAction.IDLE
    }

    fun orientationOf(worker: PlacedShopObject.Worker): Orientation {
        val heading = walkersById[worker.id]?.closingHeading
        if (heading != null && actionOf(worker) in onFoot) return heading
        return WorkerActionResolver.orientationFor(worker, shopFloor.workerAnimationState(worker.id))
    }

    private fun advance(worker: PlacedShopObject.Worker, deltaSeconds: Float) {
        val position = simulatedPositionOf(worker)
        val walker = walkersById.getOrPut(worker.id) { Walker(worker.position, position.worldX, position.worldY) }
        walker.isWaiting = isWayTaken(worker)
        val seatId = shopFloor.seatOf(worker.id)
        if (walker.isWaiting || walker.seatId != seatId || wasCutShort(walker, worker)) {
            walker.gapX = walker.drawnX - position.worldX
            walker.gapY = walker.drawnY - position.worldY
            // Farther than a step goes wrong: it was put somewhere else.
            if (hypot(walker.gapX, walker.gapY) > MAX_GAP) clearGap(walker)
        }
        if (walker.isWaiting) comeUpToTile(walker, worker, position, deltaSeconds) else closeGap(walker, deltaSeconds)

        val drawnX = position.worldX + walker.gapX
        val drawnY = position.worldY + walker.gapY
        // A frame without time moves nobody, and must not turn them either.
        if (deltaSeconds > 0f) {
            val isClosing = walker.gapX != 0f || walker.gapY != 0f
            walker.closingHeading =
                if (isClosing) headingOf(drawnX - walker.drawnX, drawnY - walker.drawnY) else null
        }
        walker.drawnX = drawnX
        walker.drawnY = drawnY
        walker.seatId = seatId
        walker.tile = worker.position
        walker.nextTile = nextTileOf(worker)
        walker.progress = worker.movementProgress
        walker.isLastTile = worker.movementPath.size == 1
    }

    private fun isWayTaken(worker: PlacedShopObject.Worker): Boolean {
        val nextTile = worker.movementPath.firstOrNull() ?: return false
        val animation = shopFloor.workerAnimationState(worker.id)
        if (animation.isBusy || animation.beltRidePhase != null) return false
        return shopFloor.isOccupied(nextTile, ignoreObjectId = worker.id, ignoreProductId = worker.carriedProductId)
    }

    /** True when the worker did not get from where it was to where it is by walking on. */
    private fun wasCutShort(before: Walker, worker: PlacedShopObject.Worker): Boolean {
        if (worker.position != before.tile) return worker.position != before.nextTile
        // A longer route eases the same step differently, which also moves the worker.
        val isSameStep = nextTileOf(worker) == before.nextTile &&
            (worker.movementPath.size == 1) == before.isLastTile
        return before.progress > 0f && (!isSameStep || worker.movementProgress < before.progress)
    }

    /**
     * A waiting worker stands on its tile, or where it stopped between that and the taken one. One
     * that is still behind its tile walks up to it, or it would fall back further with every wait.
     */
    private fun comeUpToTile(
        walker: Walker,
        worker: PlacedShopObject.Worker,
        position: RenderPosition,
        deltaSeconds: Float
    ) {
        val nextTile = worker.movementPath.first()
        val tileX = shopFloor.grid.worldXFor(worker.position)
        val tileY = shopFloor.grid.worldYFor(worker.position)
        val behindX = walker.drawnX - tileX
        val behindY = walker.drawnY - tileY
        val aheadX = (nextTile.x - worker.position.x).toFloat()
        val aheadY = (nextTile.y - worker.position.y).toFloat()
        val distance = hypot(behindX, behindY)
        val isInLine = abs(behindX * aheadY - behindY * aheadX) < STANDING
        val isPastTile = isInLine && behindX * aheadX + behindY * aheadY >= 0f
        if (isPastTile || distance == 0f) return
        val left = (distance - CLOSING_SPEED * deltaSeconds).coerceAtLeast(0f) / distance
        walker.gapX = tileX + behindX * left - position.worldX
        walker.gapY = tileY + behindY * left - position.worldY
    }

    private fun closeGap(walker: Walker, deltaSeconds: Float) {
        val gap = hypot(walker.gapX, walker.gapY)
        val left = gap - CLOSING_SPEED * deltaSeconds
        if (left <= 0f) {
            clearGap(walker)
        } else {
            walker.gapX *= left / gap
            walker.gapY *= left / gap
        }
    }

    private fun clearGap(walker: Walker) {
        walker.gapX = 0f
        walker.gapY = 0f
    }

    private fun headingOf(dx: Float, dy: Float): Orientation? = when {
        abs(dx) < STANDING && abs(dy) < STANDING -> null
        abs(dx) >= abs(dy) -> if (dx > 0f) Orientation.EAST else Orientation.WEST
        dy > 0f -> Orientation.NORTH
        else -> Orientation.SOUTH
    }

    private fun simulatedPositionOf(worker: PlacedShopObject.Worker): RenderPosition {
        // On the grid a cat stands beside the machine or box that it sits on.
        shopFloor.seatOf(worker.id)?.let(shopFloor::findObjectById)?.let { return shopFloor.renderCenterOf(it) }
        val startX = shopFloor.grid.worldXFor(worker.position)
        val startY = shopFloor.grid.worldYFor(worker.position)
        val nextTile = nextTileOf(worker) ?: return RenderPosition(startX, startY)
        val progress = drawnProgressOf(worker)
        return RenderPosition(
            worldX = startX + (shopFloor.grid.worldXFor(nextTile) - startX) * progress,
            worldY = startY + (shopFloor.grid.worldYFor(nextTile) - startY) * progress
        )
    }

    /** A belt takes its rider along, even when the rider has got a route that goes another way. */
    private fun nextTileOf(worker: PlacedShopObject.Worker): TileCoordinate? =
        if (shopFloor.workerAnimationState(worker.id).beltRidePhase == BeltRidePhase.RIDING) {
            shopFloor.grid.nextBeltTile(worker.position)
        } else {
            worker.movementPath.firstOrNull()
        }

    /** A belt carries its rider at a constant speed; only a walk is eased. */
    private fun drawnProgressOf(worker: PlacedShopObject.Worker): Float {
        val progress = worker.movementProgress.coerceIn(0f, 1f)
        val animation = shopFloor.workerAnimationState(worker.id)
        if (animation.beltRidePhase != null) return progress
        return easedWalkProgress(
            progress,
            isFirstTile = !animation.isInStride,
            isLastTile = worker.movementPath.size == 1
        )
    }

    private companion object {
        val standing = setOf(
            SpriteAction.IDLE.id,
            SpriteAction.DRINK.id,
            SpriteAction.SIT.id,
            SpriteAction.PET.id,
            SpriteAction.WRITE.id,
            SpriteAction.BREAK.id
        )
        val onFoot = standing + setOf(
            SpriteAction.WALK.id,
            SpriteAction.CARRY.id,
            SpriteAction.PURSUE.id
        )

        /** World units a second at which a worker walks a gap: a brisk walk. */
        const val CLOSING_SPEED = GameConfig.tileSize * 2.5f

        /** The longest gap that is walked. */
        const val MAX_GAP = GameConfig.tileSize * 3f
        const val STANDING = 0.01f
    }
}
