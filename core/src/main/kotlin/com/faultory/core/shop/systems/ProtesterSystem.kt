package com.faultory.core.shop.systems

import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.WorkerProfile
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.VisitorReachedTargetEvent
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ProtesterState
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.VisitorPhase
import com.faultory.core.shop.VisitorState

/**
 * What a protester does between the door and the way out: walks to the nearest machine that is not
 * broken, breaks it and goes to the next one, until it has broken enough. While it can reach none, it
 * strolls about. [MachineBreaking] does the rest to the machine, and [VisitorSystem] shows the
 * protester out when its time is up.
 *
 * Several protesters may go for one machine. Whoever finds their machine broken or gone looks again,
 * and a machine that somebody else broke does not count for them.
 */
internal class ProtesterSystem(
    private val access: VisitorAccess,
    private val roster: VisitorRoster,
    private val protesters: Protesters,
    private val steps: VisitorSteps,
    private val breaking: MachineBreaking,
    private val chance: ChanceOracle,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : SimulationSystem {
    override val phase = SimulationPhase.VISITORS

    override fun step(context: SystemContext) {
        for (visitor in roster.visitors.toList()) {
            val behaviour = protesters.behaviourOf(visitor) ?: continue
            val protester = access.findObjectById(visitor.workerId) as? PlacedShopObject.Worker ?: continue
            when (visitor.phase) {
                VisitorPhase.ARRIVING ->
                    if (steps.isFreeToWalk(protester)) {
                        approach(visitor, protester, context.workerProfilesById[protester.catalogId], behaviour)
                    }
                VisitorPhase.STAYING -> attack(visitor, protester, behaviour, context.deltaSeconds)
                VisitorPhase.LEAVING -> Unit
            }
        }
    }

    private fun approach(
        saved: VisitorState,
        protester: PlacedShopObject.Worker,
        profile: WorkerProfile?,
        behaviour: VisitorBehaviour.BreakMachines
    ) {
        val target = access.workingMachine(saved.targetObjectId)
        val isTargetLost = saved.targetObjectId != null && target == null
        val visitor = if (isTargetLost) saved.withoutTarget() else saved
        if (isTargetLost) {
            access.updateWorker(protester.id) { it.followPath(emptyList()) }
            roster.put(visitor)
        }
        when {
            protester.movementPath.isNotEmpty() -> Unit
            target != null && protester.position in steps.tilesBeside(access.occupiedTilesFor(target), protester) ->
                startAttack(visitor, protester, target, behaviour)
            visitor.replanSeconds <= 0f -> goToNearest(visitor, protester, profile, behaviour)
        }
    }

    private fun VisitorState.withoutTarget(): VisitorState = copy(
        phase = VisitorPhase.ARRIVING,
        target = null,
        targetObjectId = null,
        replanSeconds = 0f,
        protester = protester.copy(breakSeconds = 0f)
    )

    private fun isBeside(machine: PlacedShopObject.Machine, protester: PlacedShopObject.Worker): Boolean =
        access.distanceBetween(machine, protester.position) == 1

    private fun goToNearest(
        visitor: VisitorState,
        protester: PlacedShopObject.Worker,
        profile: WorkerProfile?,
        behaviour: VisitorBehaviour.BreakMachines
    ) {
        val machineByTile = LinkedHashMap<TileCoordinate, PlacedShopObject.Machine>()
        for (machine in access.workingMachines) {
            for (tile in steps.tilesBeside(access.occupiedTilesFor(machine), protester)) {
                machineByTile.putIfAbsent(tile, machine)
            }
        }
        val path = machineByTile.keys.takeIf { it.isNotEmpty() }?.let { steps.findPath(protester, profile, it) }
        if (path == null) {
            steps.stroll(visitor.withoutTarget(), protester, profile, behaviour.strollTiles, chance)
            return
        }
        val target = machineByTile.getValue(path.lastOrNull() ?: protester.position)
        steps.walk(visitor.copy(targetObjectId = target.id), protester, path)
    }

    private fun startAttack(
        visitor: VisitorState,
        protester: PlacedShopObject.Worker,
        machine: PlacedShopObject.Machine,
        behaviour: VisitorBehaviour.BreakMachines
    ) {
        val facing = access.occupiedTilesFor(machine)
            .firstNotNullOfOrNull { Orientation.between(protester.position, it) }
        if (facing != null) access.updateWorker(protester.id) { it.orientation = facing }
        roster.put(
            visitor.copy(
                phase = VisitorPhase.STAYING,
                protester = visitor.protester.copy(breakSeconds = behaviour.breakSeconds)
            )
        )
        events.publish {
            VisitorReachedTargetEvent(
                objectId = protester.id,
                kindId = visitor.kindId,
                tile = protester.position,
                levelId = it
            )
        }
    }

    private fun attack(
        visitor: VisitorState,
        protester: PlacedShopObject.Worker,
        behaviour: VisitorBehaviour.BreakMachines,
        deltaSeconds: Float
    ) {
        val machine = access.workingMachine(visitor.targetObjectId)
        if (machine == null || !isBeside(machine, protester)) {
            roster.put(visitor.withoutTarget())
            return
        }
        val breakSeconds = visitor.protester.breakSeconds - deltaSeconds
        if (breakSeconds > 0f) {
            roster.put(visitor.copy(protester = visitor.protester.copy(breakSeconds = breakSeconds)))
            return
        }
        breaking.breakDown(machine, protester.id)
        val brokenMachines = visitor.protester.brokenMachines + 1
        val done = visitor.withoutTarget().copy(protester = ProtesterState(brokenMachines = brokenMachines))
        roster.put(if (brokenMachines >= behaviour.machineLimit) done.leaving() else done)
    }
}
