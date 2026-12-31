package com.faultory.core.shop.systems

import com.faultory.core.content.FixtureProfile
import com.faultory.core.content.MachineType
import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.WorkerProfile
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.VisitorReachedTargetEvent
import com.faultory.core.shop.LeftSeat
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.VisitorPhase
import com.faultory.core.shop.VisitorState

/**
 * What a cat does between the door and the way out: sits on a machine or a belt for a while, then
 * looks for another seat. A free cardboard box near by goes before any other seat. [VisitorSystem]
 * lets the cat go when its time is up.
 *
 * On the grid a cat stands beside the machine or box that it sits on, and on the belt tile itself.
 * Each seat holds one cat, and it is taken from the moment a cat sets off to it.
 */
internal class CatSystem(
    private val access: VisitorAccess,
    private val roster: VisitorRoster,
    private val schedule: WaveSchedule,
    private val steps: VisitorSteps,
    private val chance: ChanceOracle,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : SimulationSystem {
    private val grid get() = access.grid

    override val phase = SimulationPhase.VISITORS

    /** What a cat can sit on, and where it stands for that. A belt tile has no [unitId]. */
    private class Seat(val unitId: String?, val tiles: Set<TileCoordinate>)

    override fun step(context: SystemContext) {
        for (visitor in roster.visitors.toList()) {
            val behaviour = schedule.visitorsById[visitor.kindId]?.behaviour as? VisitorBehaviour.SitAround ?: continue
            val cat = access.findObjectById(visitor.workerId) as? PlacedShopObject.Worker ?: continue
            val profile = context.workerProfilesById[cat.catalogId]
            when (visitor.phase) {
                VisitorPhase.ARRIVING -> approach(visitor, cat, profile, behaviour)
                VisitorPhase.STAYING -> sit(visitor, cat, profile, context.deltaSeconds)
                VisitorPhase.LEAVING -> Unit
            }
        }
    }

    private fun approach(
        visitor: VisitorState,
        cat: PlacedShopObject.Worker,
        profile: WorkerProfile?,
        behaviour: VisitorBehaviour.SitAround
    ) {
        if (!steps.isFreeToWalk(cat)) return
        val unit = visitor.targetObjectId?.let(access::findObjectById)
        val isSeatSold = visitor.targetObjectId != null && unit == null
        val isWalking = cat.movementPath.isNotEmpty()
        when {
            isSeatSold -> {
                access.updateWorker(cat.id) { it.followPath(emptyList()) }
                chooseSeat(visitor.withoutSeat(), cat, profile)
            }
            !isWalking && isAtSeat(visitor, cat, unit) -> sitDown(visitor, cat, unit, behaviour)
            visitor.replanSeconds > 0f || isWalking && boxProfileOf(unit) != null -> Unit
            goTo(freeBoxesNear(cat, visitor).filterNot { it.wasLeftBy(visitor) }, visitor, cat, profile) -> Unit
            // Its way is still good; look for a box again after the cooldown.
            isWalking -> steps.rest(visitor)
            else -> chooseSeat(visitor, cat, profile)
        }
    }

    private fun sit(
        visitor: VisitorState,
        cat: PlacedShopObject.Worker,
        profile: WorkerProfile?,
        deltaSeconds: Float
    ) {
        val sittingSeconds = visitor.sittingSeconds - deltaSeconds
        val isSeatSold = visitor.targetObjectId != null && access.findObjectById(visitor.targetObjectId) == null
        if (sittingSeconds > 0f && !isSeatSold) {
            roster.put(visitor.copy(sittingSeconds = sittingSeconds))
            return
        }
        val restless = visitor.withoutSeat()
            .copy(leftSeat = LeftSeat(tile = visitor.target, objectId = visitor.targetObjectId))
        roster.put(restless)
        if (steps.isFreeToWalk(cat)) chooseSeat(restless, cat, profile)
    }

    private fun VisitorState.withoutSeat(): VisitorState = copy(
        phase = VisitorPhase.ARRIVING,
        target = null,
        targetObjectId = null,
        sittingSeconds = 0f,
        replanSeconds = 0f
    )

    private fun isAtSeat(visitor: VisitorState, cat: PlacedShopObject.Worker, unit: PlacedShopObject?): Boolean =
        if (unit == null) cat.position == visitor.target else cat.position in tilesBeside(unit, cat)

    private fun sitDown(
        visitor: VisitorState,
        cat: PlacedShopObject.Worker,
        unit: PlacedShopObject?,
        behaviour: VisitorBehaviour.SitAround
    ) {
        roster.put(
            visitor.copy(
                phase = VisitorPhase.STAYING,
                sittingSeconds = boxProfileOf(unit)?.staySeconds ?: behaviour.sitSeconds,
                leftSeat = null
            )
        )
        events.publish {
            VisitorReachedTargetEvent(objectId = cat.id, kindId = visitor.kindId, tile = cat.position, levelId = it)
        }
    }

    /**
     * Sets off to a free box, or to the seat it wanted before, or to a random one, or else to the
     * nearest that it can reach. It goes back to the seat that it got up from only when it can reach
     * no other.
     */
    private fun chooseSeat(visitor: VisitorState, cat: PlacedShopObject.Worker, profile: WorkerProfile?) {
        val (leftBoxes, boxes) = freeBoxesNear(cat, visitor).partition { it.wasLeftBy(visitor) }
        if (goTo(boxes, visitor, cat, profile)) return
        val (leftMachines, machines) = freeMachines(cat, visitor).partition { it.wasLeftBy(visitor) }
        val (leftBeltTiles, beltTiles) = freeBeltTiles(cat, visitor).partition { it.wasLeftBy(visitor) }
        val seats = machines + beltTiles
        val chosen = seats.firstOrNull { it.isWantedBy(visitor) } ?: pickSeat(machines, beltTiles)
        val isOnItsWay = goTo(listOfNotNull(chosen), visitor, cat, profile) ||
            goTo(seats, visitor, cat, profile) ||
            goTo(leftBoxes + leftMachines + leftBeltTiles, visitor, cat, profile)
        if (!isOnItsWay) steps.walk(visitor.withoutSeat(), cat, path = null)
    }

    private fun Seat.wasLeftBy(visitor: VisitorState): Boolean {
        val left = visitor.leftSeat ?: return false
        return unitId == left.objectId && (unitId != null || left.tile in tiles)
    }

    private fun Seat.isWantedBy(visitor: VisitorState): Boolean =
        if (unitId == null) visitor.targetObjectId == null && visitor.target in tiles
        else unitId == visitor.targetObjectId

    /** A machine as often as a belt tile, although there are many more tiles. */
    private fun pickSeat(machines: List<Seat>, beltTiles: List<Seat>): Seat? {
        val kinds = listOf(machines, beltTiles).filter { it.isNotEmpty() }
        if (kinds.isEmpty()) return null
        val seats = kinds[chance.pick(ChanceKind.VISITOR_TARGET, kinds.size)]
        return seats[chance.pick(ChanceKind.VISITOR_TARGET, seats.size)]
    }

    /** Sets off to the nearest reachable of [seats]; false when there is none. */
    private fun goTo(
        seats: List<Seat>,
        visitor: VisitorState,
        cat: PlacedShopObject.Worker,
        profile: WorkerProfile?
    ): Boolean {
        val seatByTile = LinkedHashMap<TileCoordinate, Seat>()
        for (seat in seats) for (tile in seat.tiles) seatByTile.putIfAbsent(tile, seat)
        if (seatByTile.isEmpty()) return false
        val path = steps.findPath(cat, profile, seatByTile.keys) ?: return false
        val seat = seatByTile.getValue(path.lastOrNull() ?: cat.position)
        steps.walk(visitor.copy(targetObjectId = seat.unitId), cat, path)
        return true
    }

    private fun freeBoxesNear(cat: PlacedShopObject.Worker, visitor: VisitorState): List<Seat> =
        access.fixtures<FixtureProfile.CardboardBox>()
            .filter { (box, profile) -> access.distanceBetween(box, cat.position) <= profile.radiusTiles }
            .mapNotNull { (box, _) -> seatAt(box, cat, visitor) }

    /** Only a machine that works is worth sitting on: a cat on it stops the work. */
    private fun freeMachines(cat: PlacedShopObject.Worker, visitor: VisitorState): List<Seat> =
        access.placedMachines
            .filter { access.machineSpecsById[it.catalogId]?.type in WORKING_TYPES }
            .mapNotNull { seatAt(it, cat, visitor) }

    private fun seatAt(unit: PlacedShopObject, cat: PlacedShopObject.Worker, visitor: VisitorState): Seat? =
        if (othersThan(visitor).any { it.targetObjectId == unit.id }) null
        else Seat(unit.id, tilesBeside(unit, cat)).takeIf { it.tiles.isNotEmpty() }

    private fun freeBeltTiles(cat: PlacedShopObject.Worker, visitor: VisitorState): List<Seat> {
        val taken = othersThan(visitor).mapNotNullTo(HashSet()) { it.target }
        return grid.beltTiles
            .filter { it !in taken && it !in grid.doorTiles && !access.isOccupied(it, ignoreObjectId = cat.id) }
            .map { Seat(unitId = null, tiles = setOf(it)) }
    }

    private fun othersThan(visitor: VisitorState): List<VisitorState> =
        roster.visitors.filter { it.workerId != visitor.workerId && it.phase != VisitorPhase.LEAVING }

    private fun boxProfileOf(unit: PlacedShopObject?): FixtureProfile.CardboardBox? =
        unit?.let { access.machineSpecsById[it.catalogId]?.fixtureProfile as? FixtureProfile.CardboardBox }

    /** The tiles beside [unit] where [cat] keeps nobody from their work. */
    private fun tilesBeside(unit: PlacedShopObject, cat: PlacedShopObject.Worker): Set<TileCoordinate> {
        val covered = access.occupiedTilesFor(unit)
        val workplaces = access.placedMachines.flatMapTo(HashSet()) { machine ->
            access.slotPositionsFor(machine).map { it.accessTile }
        }
        access.placedWorkers.mapNotNullTo(workplaces) { it.qaPostTile }
        return covered.flatMap(grid::orthogonalNeighbors).filterTo(LinkedHashSet()) {
            it !in covered && it !in workplaces && it !in grid.beltTiles && it !in grid.doorTiles &&
                !access.isOccupied(it, ignoreObjectId = cat.id)
        }
    }

    private companion object {
        val WORKING_TYPES = setOf(MachineType.PRODUCER, MachineType.QA)
    }
}
