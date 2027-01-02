package com.faultory.core.shop.systems

import com.faultory.core.content.MachineSlotType
import com.faultory.core.shop.BeltRidePhase
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate

/** What is at the end of a belt for a person whom it carries all the way. */
internal class BeltEnds(
    private val access: DoorAccess,
    private val absentWorkers: AbsentWorkers,
    /** The machines that let nobody in. */
    private val closedMachines: MachineConditions
) {
    private val grid get() = access.grid

    /** Whether the belt has carried [worker] to its last tile. */
    fun isAtEnd(worker: PlacedShopObject.Worker): Boolean =
        access.animationStateFor(worker.id).beltRidePhase == BeltRidePhase.RIDING &&
            grid.nextBeltTile(worker.position) == null

    /**
     * Whether the belt has held [worker] up for so long, behind what does not move on, that they give up
     * the ride. It holds for everybody on a belt, staff included: a job behind a jam would never get done.
     */
    fun isJammed(worker: PlacedShopObject.Worker): Boolean {
        val animation = access.animationStateFor(worker.id)
        return animation.beltRidePhase == BeltRidePhase.RIDING &&
            animation.beltRideTimer >= JAM_SECONDS
    }

    /** Whether [worker] is at a shipping end, which takes people out of the shop as it does products. */
    fun isCarriedOut(worker: PlacedShopObject.Worker): Boolean =
        isAtEnd(worker) && grid.isShippingEdge(worker.position) && machinesAt(worker.position).isEmpty()

    fun isInMachine(workerId: String): Boolean = absentWorkers.isInMachine(workerId)

    /** Whether [worker] rides to a machine that somebody is in. They come out again, so the wait has an end. */
    fun waitsForMachine(worker: PlacedShopObject.Worker): Boolean {
        if (access.animationStateFor(worker.id).beltRidePhase == null) return false
        val end = generateSequence(worker.position, grid::nextBeltTile).take(grid.beltTiles.size).last()
        return isQueueAt(end)
    }

    /** The machine that takes in whoever arrives on the last belt tile [end] now, or null. */
    fun openMachineAt(end: TileCoordinate): PlacedShopObject.Machine? =
        machinesAt(end).firstOrNull { !closedMachines.isHalted(it.id) && !absentWorkers.isOccupied(it.id) }

    /** Whether a machine at [end] is only taken, and not closed as well, so that waiting for it makes sense. */
    fun isQueueAt(end: TileCoordinate): Boolean =
        machinesAt(end).any { !closedMachines.isHalted(it.id) && absentWorkers.isOccupied(it.id) }

    /** The machines that take in what arrives on the last belt tile [end]. */
    fun machinesAt(end: TileCoordinate): List<PlacedShopObject.Machine> =
        access.placedMachines.filter { machine ->
            access.slotPositionsFor(machine, MachineSlotType.BELT_INPUT).any { it.accessTile == end }
        }

    private companion object {
        const val JAM_SECONDS = 3f
    }
}
