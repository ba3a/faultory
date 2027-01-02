package com.faultory.core.shop

import com.faultory.core.shop.systems.WorkerReplanState
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * The whole persisted state of one [ShopFloor]: the rows [com.faultory.core.shop.systems.ShopFloorState]
 * seeds each of its tables from at construction, and what [ShopFloor.snapshot] hands back to be
 * saved. One type for both directions — save data on a normal boot, a mid-shift autosave, or a
 * fixture a test wants to start from — so seeding and saving can never drift into two shapes.
 *
 * A system whose persisted state is more than a field or two gets its own nested `@Serializable`
 * slice here (see [WetTileSnapshot]) rather than more flat fields on this record.
 *
 * [workerAnimationStates] and [workerReplanStates] are `@Transient`: both are per-frame presentation
 * / throttling state that is explicitly excluded from the save format (see the KDoc on
 * [WorkerAnimationState] and [WorkerReplanState]), so marking them `@Transient` turns that rule into
 * something the compiler holds, in the one place both seeding and saving pass through. They stay
 * ordinary constructor parameters — a test may still seed them directly — the annotation only stops
 * kotlinx.serialization from writing or reading them.
 */
@Serializable
data class ShopFloorSnapshot(
    val placements: List<PlacedShopObject> = emptyList(),
    val products: List<ShopProduct> = emptyList(),
    val machineProductionStates: List<MachineProductionState> = emptyList(),
    val qaInspectionStates: List<QaInspectionState> = emptyList(),
    val machineRecipeStates: List<MachineRecipeState> = emptyList(),
    val cash: Int = 0,
    val cleanerSpawnedThisShift: Boolean = false,
    val wetTiles: List<WetTileSnapshot> = emptyList(),
    /** Null when the shift runs without bounded luck. */
    val lesson: LessonSnapshot? = null,
    val visitors: VisitorsSnapshot = VisitorsSnapshot(),
    val tipsyWorkers: List<TipsyWorker> = emptyList(),
    val absentWorkers: List<AbsentWorker> = emptyList(),
    val beltRides: List<BeltRide> = emptyList(),
    val machinePasses: List<MachinePass> = emptyList(),
    val machineUpdates: List<MachineUpdateState> = emptyList(),
    @Transient val workerAnimationStates: Map<String, WorkerAnimationState> = emptyMap(),
    @Transient val workerReplanStates: Map<String, WorkerReplanState> = emptyMap()
)

/**
 * The worker [workerId] rides a belt and has been in [phase] for [phaseSeconds]. The one part of
 * [WorkerAnimationState] that is saved: without it, whoever a belt carries would walk off after a load.
 */
@Serializable
data class BeltRide(val workerId: String, val phase: BeltRidePhase, val phaseSeconds: Float = 0f)

/**
 * The person [worker] is off the floor, inside the machine [machineId]. They came in from the tile of
 * [worker], and come out when [remainingSeconds] are up. Below 0, they wait for a tile to come out on.
 */
@Serializable
data class MachinePass(
    val worker: PlacedShopObject.Worker,
    val machineId: String,
    val remainingSeconds: Float
)

/**
 * The update that the wave [waveId] brought. It stops the machines of [groups] one group after the
 * other; the group at [groupIndex] stands still for [remainingSeconds] more.
 */
@Serializable
data class MachineUpdateState(
    val waveId: String,
    val groups: List<List<String>>,
    val secondsPerGroup: Float,
    val groupIndex: Int = 0,
    val remainingSeconds: Float
) {
    val currentGroup: List<String> get() = groups.getOrElse(groupIndex) { emptyList() }
}

/**
 * One puddle: [tile] stays wet for [remainingSeconds] more. A row list, not a `Map<TileCoordinate,
 * Float>` — kotlinx JSON needs `allowStructuredMapKeys` for a structured map key, and this matches
 * the existing row-list idiom ([QaInspectionState], [MachineProductionState]) instead of asking
 * [com.faultory.core.config.FaultoryJson] for a new capability.
 */
@Serializable
data class WetTileSnapshot(val tile: TileCoordinate, val remainingSeconds: Float)

/** How far the waves have got, and who came with them; [com.faultory.core.shop.systems.VisitorRoster] owns it. */
@Serializable
data class VisitorsSnapshot(
    val announcedWaveIds: List<String> = emptyList(),
    val startedWaveIds: List<String> = emptyList(),
    /** Visitors of started waves who have not come in yet, in order. */
    val arrivals: List<PendingVisitor> = emptyList(),
    val visitors: List<VisitorState> = emptyList()
)

@Serializable
data class PendingVisitor(val waveId: String, val kindId: String, val doorId: String)

/** What the [PlacedShopObject.Worker] [workerId] is doing here. */
@Serializable
data class VisitorState(
    val workerId: String,
    val kindId: String,
    val waveId: String,
    val doorId: String,
    val phase: VisitorPhase = VisitorPhase.ARRIVING,
    /** The tile it walks to or stays on; null until it has chosen one. */
    val target: TileCoordinate? = null,
    /** The worker or machine it goes to; null for a kind that only looks for a tile. */
    val targetObjectId: String? = null,
    /** Until its time on the floor is up. */
    val remainingSeconds: Float,
    /** Until it may look for a way again. */
    val replanSeconds: Float = 0f,
    /** Until it gets up from where it sits and looks for another seat. */
    val sittingSeconds: Float = 0f,
    /** The seat it got up from, until it sits down again. */
    val leftSeat: LeftSeat? = null,
    /** How long it has been on one tile on its way out. */
    val blockedSeconds: Float = 0f,
    /** The tile that [blockedSeconds] counts for. */
    val blockedAt: TileCoordinate? = null,
    /** The guard who shows it out. */
    val escortId: String? = null,
    /** For a kind that inspects. */
    val inspection: InspectionState = InspectionState(),
    /** For a kind that takes workers away. */
    val agent: AgentState = AgentState(),
    /** For a kind that breaks machines. */
    val protester: ProtesterState = ProtesterState()
) {
    /** On its way out, without a way to the door yet. */
    fun leaving(): VisitorState =
        copy(phase = VisitorPhase.LEAVING, target = null, targetObjectId = null, replanSeconds = 0f)
}

/** How far an agent has got on this visit; its target is a worker unless it has an [errand]. */
@Serializable
data class AgentState(
    /** What it walks to a machine for, or does there. */
    val errand: AgentErrand? = null,
    /** Until the errand is done, once it is at the machine. */
    val errandSeconds: Float = 0f,
    /** How long it has looked for a worker in vain. */
    val idleSeconds: Float = 0f,
    val hasDecidedOnPapers: Boolean = false,
    /** The paperwork desks that have held it. */
    val servedDeskIds: List<String> = emptyList()
)

@Serializable
enum class AgentErrand {
    /** Checks the papers of a machine. */
    PAPERS,

    /** Fills in forms at a paperwork desk. */
    FORMS
}

/** How far a protester has got on this visit. */
@Serializable
data class ProtesterState(
    /** Until the machine breaks, once the protester is at it. */
    val breakSeconds: Float = 0f,
    val brokenMachines: Int = 0
)

/** What an inspector is at, and what it has written up on this visit. */
@Serializable
data class InspectionState(
    /** What it walks to or writes up. */
    val violation: Violation? = null,
    /** Until the write-up is done. */
    val writingSeconds: Float = 0f,
    /** How long it has looked for a violation in vain. */
    val idleSeconds: Float = 0f,
    val writtenProductIds: List<String> = emptyList(),
    /** The workers who have not got up since. */
    val writtenWorkerIds: List<String> = emptyList(),
    /** Every tile, still wet, of the puddles it has written up. */
    val writtenTiles: List<TileCoordinate> = emptyList(),
    val writtenBarrels: List<BarrelWriteUps> = emptyList()
)

/** One thing to write up: the unit or product [objectId], or the puddle that covers [tile]. */
@Serializable
data class Violation(
    val kind: ViolationKind,
    val objectId: String? = null,
    val tile: TileCoordinate? = null
)

@Serializable
enum class ViolationKind {
    PUDDLE,
    PRODUCT,
    FALLEN_WORKER,
    LEAKY_BARREL
}

/** The barrel [machineId] was written up [count] times, and cannot be again for [cooldownSeconds]. */
@Serializable
data class BarrelWriteUps(val machineId: String, val count: Int, val cooldownSeconds: Float)

/** Where a visitor sat: on the unit [objectId] from [tile], or on [tile] itself without one. */
@Serializable
data class LeftSeat(val tile: TileCoordinate?, val objectId: String?)

/** The worker [workerId] had a beverage from a visitor of [kindId], which wears off with time. */
@Serializable
data class TipsyWorker(val workerId: String, val kindId: String, val remainingSeconds: Float)

/**
 * A worker who is away from their job. Until they are out of the shop, they are on the floor as well;
 * [worker] is then how they come back, with the job they left.
 */
@Serializable
data class AbsentWorker(
    val worker: PlacedShopObject.Worker,
    /** Until they come back, counted from the door. */
    val remainingSeconds: Float,
    val isWalkingOut: Boolean = false,
    /** Until they may look for a way out again. */
    val replanSeconds: Float = 0f,
    /** How long they have been on one tile on their way out. */
    val blockedSeconds: Float = 0f,
    /** The tile that [blockedSeconds] counts for. */
    val blockedAt: TileCoordinate? = null
)

@Serializable
enum class VisitorPhase {
    ARRIVING,
    STAYING,
    LEAVING
}

/** How far [com.faultory.core.shop.systems.LessonChanceOracle] has got through its guarantees. */
@Serializable
data class LessonSnapshot(
    val productsRolled: Int = 0,
    val hasHadDefect: Boolean = false,
    val defectsInARow: Int = 0,
    val hasInspectedFaulty: Boolean = false,
    val hasDelivered: Boolean = false,
    val hasSabotaged: Boolean = false
)
