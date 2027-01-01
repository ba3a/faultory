package com.faultory.core.shop.systems

import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.WorkerProfile
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.ViolationWrittenUpEvent
import com.faultory.core.encounters.VisitorReachedTargetEvent
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.Violation
import com.faultory.core.shop.VisitorPhase
import com.faultory.core.shop.VisitorState
import kotlin.math.abs

/**
 * What an inspector does between the door and the way out: walks to the nearest of the [violations],
 * writes it up and looks for the next one. On the way it keeps an eye open for a nearer one. While
 * there is none, it strolls about, and leaves when that takes too long. [VisitorSystem] lets it go
 * when its time is up, which each write-up puts off.
 */
internal class InspectorSystem(
    private val access: InspectorAccess,
    private val roster: VisitorRoster,
    private val schedule: WaveSchedule,
    private val steps: VisitorSteps,
    private val violations: Violations,
    private val chance: ChanceOracle,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : SimulationSystem {
    override val phase = SimulationPhase.VISITORS

    override fun step(context: SystemContext) {
        for (saved in roster.visitors.toList()) {
            val behaviour = schedule.visitorsById[saved.kindId]?.behaviour as? VisitorBehaviour.Inspect ?: continue
            val inspector = access.findObjectById(saved.workerId) as? PlacedShopObject.Worker ?: continue
            val visitor = saved.copy(inspection = violations.refresh(saved.inspection, context.deltaSeconds))
            roster.put(visitor)
            when (visitor.phase) {
                VisitorPhase.ARRIVING -> if (steps.isFreeToWalk(inspector)) {
                    val profile = context.workerProfilesById[inspector.catalogId]
                    look(dropLostViolation(visitor, inspector), inspector, profile, behaviour, context.deltaSeconds)
                }
                VisitorPhase.STAYING -> write(visitor, inspector, context.deltaSeconds)
                VisitorPhase.LEAVING -> Unit
            }
        }
    }

    private fun look(
        visitor: VisitorState,
        inspector: PlacedShopObject.Worker,
        profile: WorkerProfile?,
        behaviour: VisitorBehaviour.Inspect,
        deltaSeconds: Float
    ) {
        val violation = visitor.inspection.violation
        if (violation != null && isAt(violation, inspector)) {
            startWriting(visitor, inspector, violation, behaviour)
            return
        }
        val isLooking = visitor.replanSeconds <= 0f
        if (isLooking && goToNearest(visitor, inspector, profile)) return
        // Between two looks it keeps to the violation it has found.
        if (!isLooking && violation != null) return

        val idleSeconds = visitor.inspection.idleSeconds + deltaSeconds
        val idle = visitor.copy(inspection = visitor.inspection.copy(violation = null, idleSeconds = idleSeconds))
        when {
            idleSeconds >= behaviour.patienceSeconds -> roster.put(idle.leaving())
            !isLooking -> roster.put(idle)
            inspector.movementPath.isNotEmpty() -> steps.rest(idle)
            else -> stroll(idle, inspector, profile, behaviour.strollTiles)
        }
    }

    /** A violation that is over before the inspector gets there is forgotten, and the inspector looks again. */
    private fun dropLostViolation(visitor: VisitorState, inspector: PlacedShopObject.Worker): VisitorState {
        val violation = visitor.inspection.violation ?: return visitor
        if (violations.isOpen(violation, visitor.inspection)) return visitor
        access.updateWorker(inspector.id) { it.followPath(emptyList()) }
        return visitor
            .copy(target = null, replanSeconds = 0f, inspection = visitor.inspection.copy(violation = null))
            .also(roster::put)
    }

    private fun isAt(violation: Violation, inspector: PlacedShopObject.Worker): Boolean =
        inspector.movementPath.isEmpty() && inspector.position in violations.placesFor(violation, inspector)

    /** Sets off to the nearest violation that it can reach; false when there is none. */
    private fun goToNearest(
        visitor: VisitorState,
        inspector: PlacedShopObject.Worker,
        profile: WorkerProfile?
    ): Boolean {
        val violationByTile = LinkedHashMap<TileCoordinate, Violation>()
        for (violation in violations.openFor(visitor.inspection)) {
            for (tile in violations.placesFor(violation, inspector)) violationByTile.putIfAbsent(tile, violation)
        }
        if (violationByTile.isEmpty()) return false
        val path = steps.findPath(inspector, profile, violationByTile.keys) ?: return false
        if (path.isEmpty()) access.updateWorker(inspector.id) { it.followPath(path) }
        val violation = violationByTile.getValue(path.lastOrNull() ?: inspector.position)
        val inspection = visitor.inspection.copy(violation = violation, idleSeconds = 0f)
        steps.walk(visitor.copy(inspection = inspection), inspector, path)
        return true
    }

    private fun stroll(
        visitor: VisitorState,
        inspector: PlacedShopObject.Worker,
        profile: WorkerProfile?,
        strollTiles: Int
    ) {
        val center = inspector.position
        val near = (-strollTiles..strollTiles).flatMap { x ->
            val reach = strollTiles - abs(x)
            (-reach..reach).map { y -> TileCoordinate(center.x + x, center.y + y) }
        }.filter { it != center && access.grid.isBuildable(it) }
        val places = steps.standingTiles(near, inspector).toList()
        val goal = if (places.isEmpty()) null else places[chance.pick(ChanceKind.VISITOR_TARGET, places.size)]
        steps.walk(visitor, inspector, goal?.let { steps.findPath(inspector, profile, setOf(it)) })
    }

    /** The visit gets longer at once, so that no write-up is cut off by its end. */
    private fun startWriting(
        visitor: VisitorState,
        inspector: PlacedShopObject.Worker,
        violation: Violation,
        behaviour: VisitorBehaviour.Inspect
    ) {
        val facing = violations.tilesOf(violation).firstNotNullOfOrNull { Orientation.between(inspector.position, it) }
        if (facing != null) access.updateWorker(inspector.id) { it.orientation = facing }
        roster.put(
            visitor.copy(
                phase = VisitorPhase.STAYING,
                remainingSeconds = visitor.remainingSeconds + behaviour.extraSeconds,
                inspection = violations.writeUp(violation, visitor.inspection)
                    .copy(writingSeconds = behaviour.writeUpSeconds)
            )
        )
        events.publish {
            VisitorReachedTargetEvent(
                objectId = inspector.id,
                kindId = visitor.kindId,
                tile = inspector.position,
                levelId = it
            )
        }
    }

    private fun write(visitor: VisitorState, inspector: PlacedShopObject.Worker, deltaSeconds: Float) {
        val writingSeconds = visitor.inspection.writingSeconds - deltaSeconds
        if (writingSeconds > 0f) {
            roster.put(visitor.copy(inspection = visitor.inspection.copy(writingSeconds = writingSeconds)))
            return
        }
        roster.put(
            visitor.copy(
                phase = VisitorPhase.ARRIVING,
                target = null,
                replanSeconds = 0f,
                inspection = visitor.inspection.copy(violation = null, writingSeconds = 0f)
            )
        )
        val violation = visitor.inspection.violation ?: return
        events.publish {
            ViolationWrittenUpEvent(
                objectId = inspector.id,
                violation = violation.kind,
                tile = inspector.position,
                levelId = it
            )
        }
    }
}
