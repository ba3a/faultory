package com.faultory.core.shop.systems

import com.faultory.core.content.MachineSlotType
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.WorkerBoardedBeltEvent
import com.faultory.core.encounters.WorkerEnteredMachineEvent
import com.faultory.core.encounters.WorkerLeftBeltEvent
import com.faultory.core.encounters.WorkerLeftMachineEvent
import com.faultory.core.shop.BeltRidePhase
import com.faultory.core.shop.MachinePass
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.WorkerAnimationState
import kotlin.random.Random

/**
 * What becomes of anyone whom a belt has carried to its end: through the machine there, one at a time,
 * and on along its output belt. A broken or [updating] machine lets nobody in, and they step off in
 * front of it, as they do where there is no machine, and where a jam on the belt keeps them from its end.
 * Whoever is inside when an update stops the machine waits there until it goes on.
 * [VisitorSystem] sees those out who arrive at a shipping end.
 *
 * Whoever is in a machine is off the floor, and the machine is halted ([OccupiedMachines]).
 */
internal class BeltEndSystem(
    private val access: BeltEndAccess,
    private val ends: BeltEnds,
    private val absentWorkers: AbsentWorkers,
    private val updating: MachineConditions,
    private val random: Random,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : SimulationSystem {
    private val grid get() = access.grid
    private val freeTiles = FreeTiles(world = access, occupancy = access)

    override val phase = SimulationPhase.VISITORS

    override fun step(context: SystemContext) {
        for (pass in absentWorkers.passes.toList()) advance(pass, context.deltaSeconds)
        for (worker in access.placedWorkers.toList()) {
            when {
                ends.isAtEnd(worker) -> arrive(worker)
                ends.waitsForMachine(worker) -> restartJamTime(worker)
                ends.isJammed(worker) -> stepOff(worker)
            }
        }
    }

    private fun arrive(worker: PlacedShopObject.Worker) {
        val open = ends.openMachineAt(worker.position)
        when {
            open != null -> enter(open, worker)
            ends.isQueueAt(worker.position) || ends.isCarriedOut(worker) -> Unit
            else -> stepOff(worker)
        }
    }

    /** The wait for a machine is no jam: once it is free, the queue gets the full time to move on. */
    private fun restartJamTime(worker: PlacedShopObject.Worker) {
        val animation = access.animationStateFor(worker.id)
        if (animation.beltRidePhase != BeltRidePhase.RIDING || animation.beltRideTimer == 0f) return
        access.updateAnimation(worker.id) { it.copy(beltRideTimer = 0f) }
    }

    private fun stepOff(worker: PlacedShopObject.Worker) =
        access.updateAnimation(worker.id) { it.copy(beltRidePhase = BeltRidePhase.EXITING, beltRideTimer = 0f) }

    private fun enter(machine: PlacedShopObject.Machine, worker: PlacedShopObject.Worker) {
        access.removePlacedObject(worker.id)
        absentWorkers.put(MachinePass(worker, machine.id, passSeconds(machine)))
        events.publish { WorkerLeftBeltEvent(objectId = worker.id, tile = worker.position, levelId = it) }
        events.publish {
            WorkerEnteredMachineEvent(
                objectId = worker.id,
                machineId = machine.id,
                tile = worker.position,
                levelId = it
            )
        }
    }

    private fun passSeconds(machine: PlacedShopObject.Machine): Float {
        val spec = access.machineSpecsById.getValue(machine.catalogId)
        val workingSeconds = spec.recipe?.durationSeconds ?: spec.operationDurationSeconds
        val tuning = access.floorTuning
        val jitter = (random.nextFloat() * 2f - 1f) * tuning.machinePassJitterShare
        return workingSeconds * tuning.machinePassFactor * (1f + jitter)
    }

    private fun advance(saved: MachinePass, deltaSeconds: Float) {
        val isUpdating = updating.isHalted(saved.machineId)
        val pass = if (isUpdating) saved else saved.copy(remainingSeconds = saved.remainingSeconds - deltaSeconds)
        absentWorkers.put(pass)
        val machine = access.findObjectById(pass.machineId) as? PlacedShopObject.Machine
        if (machine == null || machine.isBroken) {
            stepOut(pass, setOf(pass.worker.position))
            return
        }
        if (isUpdating || pass.remainingSeconds > 0f) return
        val output = access.slotPositionsFor(machine, MachineSlotType.BELT_OUTPUT).firstOrNull()?.accessTile
            ?.takeIf { it in grid.beltTiles }
        when {
            output != null && !access.isOccupied(output) -> rideOn(pass, output)
            // A jammed output belt keeps nobody in for good.
            output == null || pass.remainingSeconds <= -PATIENCE_SECONDS ->
                stepOut(pass, access.occupiedTilesFor(machine))
        }
    }

    private fun rideOn(pass: MachinePass, output: TileCoordinate) {
        putBack(pass, output)
        access.updateAnimation(pass.worker.id) { WorkerAnimationState(beltRidePhase = BeltRidePhase.RIDING) }
        events.publish { WorkerBoardedBeltEvent(objectId = pass.worker.id, tile = output, levelId = it) }
    }

    /** Onto the free tile nearest to [origin]; on a full floor they wait inside for one. */
    private fun stepOut(pass: MachinePass, origin: Set<TileCoordinate>) {
        putBack(pass, freeTiles.nearestOnFloor(origin) ?: return)
    }

    private fun putBack(pass: MachinePass, tile: TileCoordinate) {
        absentWorkers.removePass(pass.worker.id)
        access.addPlacedObject(pass.worker.copy(position = tile, movementPath = emptyList(), movementProgress = 0f))
        events.publish {
            WorkerLeftMachineEvent(
                objectId = pass.worker.id,
                machineId = pass.machineId,
                tile = tile,
                levelId = it
            )
        }
    }

    private companion object {
        const val PATIENCE_SECONDS = 10f
    }
}
