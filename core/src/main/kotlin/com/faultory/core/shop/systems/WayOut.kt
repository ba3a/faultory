package com.faultory.core.shop.systems

import com.faultory.core.content.WorkerProfile
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate

/** How anyone finds a way out of the shop, and when they count as out. */
internal class WayOut(
    private val access: DoorAccess,
    private val steps: VisitorSteps,
    private val doorKeeper: DoorKeeper,
    private val beltEnds: BeltEnds
) {
    private val grid get() = access.grid

    /**
     * Whether [worker] is at a door, or has been on one tile for so long ([blockedSeconds]) that they
     * are taken off the floor where they stand. So nobody gets stuck for good.
     */
    fun isOut(worker: PlacedShopObject.Worker, blockedSeconds: Float): Boolean =
        blockedSeconds >= PATIENCE_SECONDS || worker.position in grid.doorTiles && steps.isFreeToWalk(worker)

    /** Whether a belt takes [worker] out at its shipping end. */
    fun isCarriedOut(worker: PlacedShopObject.Worker): Boolean = beltEnds.isCarriedOut(worker)

    /** Whether [workerId] is off the floor only until they come out of a machine. */
    fun isInMachine(workerId: String): Boolean = beltEnds.isInMachine(workerId)

    /**
     * How long [worker] has been on one tile now, after [secondsBefore] on [tileBefore]. Any time
     * there counts, since a walker sees only at the end of a step that it cannot go on, but not the wait
     * for somebody who is in a machine.
     */
    fun blockedSeconds(
        worker: PlacedShopObject.Worker,
        tileBefore: TileCoordinate?,
        secondsBefore: Float,
        deltaSeconds: Float
    ): Float {
        val before = if (worker.position == tileBefore) secondsBefore else 0f
        val isHeldUp = access.animationStateFor(worker.id).isBusy || beltEnds.waitsForMachine(worker)
        return before + if (isHeldUp) 0f else deltaSeconds
    }

    /** The way to the nearest door, or null when there is none now; whoever stands idle at its end steps away. */
    fun pathFor(
        worker: PlacedShopObject.Worker,
        workerProfilesById: Map<String, WorkerProfile>
    ): List<TileCoordinate>? {
        val path = steps.findPath(worker, workerProfilesById[worker.catalogId], grid.doorTiles)
        // The way may end at a door that somebody stands on, or lead through one.
        val neededDoors = path?.takeLast(1) ?: grid.doorTiles
        neededDoors.forEach { doorKeeper.clear(it, workerProfilesById) }
        return path
    }

    private companion object {
        const val PATIENCE_SECONDS = 10f
    }
}
