package com.faultory.core.shop

import com.faultory.core.content.*
import com.faultory.core.encounters.CashFlowReason
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.graphics.InteractionCatalog
import com.faultory.core.graphics.InteractionDefinition
import com.faultory.core.shop.pathfinding.DefaultMovementStrategyResolver
import com.faultory.core.shop.pathfinding.MovementStrategyResolver
import com.faultory.core.shop.systems.*
import com.faultory.core.systems.BeltSupplyFeeder
import kotlin.random.Random

/**
 * The shop floor: it wires the simulation systems together, runs them from the phase
 * [schedule] each tick, and exposes read-only views of the world plus a thin set of delegators
 * for the UI's commands.
 *
 * It **contains no rules.** Per-frame behaviour lives in the [SimulationSystem] classes ordered by
 * [SimulationPhase]; the UI's placement / rotation / upgrade commands go to [PlacementSystem] and
 * worker assignment to [AssignmentSystem]. A method on this class is either a one-line delegate or
 * a read-through to [ShopFloorState] — anything longer belongs in a system.
 */
class ShopFloor(
    val blueprint: ShopBlueprint,
    private val machineSpecsById: Map<String, MachineSpec>,
    snapshot: ShopFloorSnapshot = ShopFloorSnapshot(),
    private val productDefinitionsById: Map<String, ProductDefinition> = emptyMap(),
    private val beltSupplyFeeder: BeltSupplyFeeder? = null,
    private val waveSchedule: WaveSchedule = WaveSchedule(),
    private val movementStrategyResolver: MovementStrategyResolver = DefaultMovementStrategyResolver,
    random: Random = Random.Default,
    private val chanceOracle: ChanceOracle = RandomChanceOracle(random),
    private val events: ShopFloorEvents = ShopFloorEvents(),
    private val cleanerSpawnGate: CleanerSpawnGate? = null,
    private val interactionCatalogProvider: () -> InteractionCatalog? = { null },
    availableUpgradeIds: List<String> = emptyList(),
    costumesById: Map<String, CostumeDefinition> = emptyMap()
) {

    val grid = ShopGrid(blueprint)
    val beltTopology = BeltTopology(blueprint, grid)

    /**
     * The whole mutable world. `internal` so `ShopFloorSimulationIndexIntegrityTest` can compare the
     * indexes it derives against a from-scratch rebuild after running the schedule, the way
     * [schedule] is `internal` for `SimulationScheduleTest`. Nothing else reaches for it: systems
     * take a narrow `*Access` interface and this class delegates.
     */
    internal val state: ShopFloorState = ShopFloorState(
        grid = grid,
        machineSpecsById = machineSpecsById,
        productDefinitionsById = productDefinitionsById,
        floorTuning = blueprint.floorTuning,
        snapshot = snapshot,
        events = events
    )

    internal val wetFloor: WetFloor = WetFloor(snapshot.wetTiles)
    private val visitorRoster: VisitorRoster = VisitorRoster(snapshot.visitors)
    private val tipsyWorkers: TipsyWorkers = TipsyWorkers(waveSchedule, snapshot.tipsyWorkers)
    private val absentWorkers: AbsentWorkers = AbsentWorkers(snapshot.absentWorkers, snapshot.machinePasses)
    private val sittingCats: SittingCats = SittingCats(visitorRoster, waveSchedule)
    private val machineUpdates: MachineUpdates = MachineUpdates(snapshot.machineUpdates)
    private val updatingMachines: MachineConditions = UpdatingMachines(machineUpdates)
    private val brokenMachines: MachineConditions = BrokenMachines(state)
    private val machineConditions: MachineConditions =
        CombinedMachineConditions(sittingCats, brokenMachines, OccupiedMachines(absentWorkers), updatingMachines)
    private val inspectors: Inspectors = Inspectors(visitorRoster, waveSchedule, state)
    private val agents: Agents = Agents(visitorRoster, waveSchedule)
    private val protesters: Protesters = Protesters(visitorRoster, waveSchedule)
    private val availability: WorkerAvailability<*> = WorkerAvailability(state, absentWorkers)
    private val workerConditions: WorkerConditions =
        CombinedConditions(tipsyWorkers, inspectors, Costumes(costumesById, state))
    private val doorKeeper: DoorKeeper = DoorKeeper(state, movementStrategyResolver)
    private val visitorSteps: VisitorSteps =
        VisitorSteps(state, visitorRoster, movementStrategyResolver, availability)
    private val beltEnds: BeltEnds =
        BeltEnds(state, absentWorkers, CombinedMachineConditions(brokenMachines, updatingMachines))
    private val wayOut: WayOut = WayOut(state, visitorSteps, doorKeeper, beltEnds)
    private val qaPostLocator: QaPostLocator =
        QaPostLocator(world = state, objects = state, occupancy = state)
    private val wetTileSystem: WetTileSystem = WetTileSystem(wetFloor, events)
    private val leakyBarrelSystem: LeakyBarrelSystem = LeakyBarrelSystem(state, wetFloor, events)
    private val unitPhaseSystem: UnitPhaseSystem = UnitPhaseSystem(state, random, events)
    private val securitySystem: SecuritySystem = SecuritySystem(
        access = state,
        movementStrategyResolver = movementStrategyResolver,
        random = random,
        escorts = VisitorEscorts(visitorRoster, waveSchedule),
        events = events
    )
    private val workerMovementSystem: WorkerMovementSystem = WorkerMovementSystem(
        access = state,
        movementStrategyResolver = movementStrategyResolver,
        wetFloor = wetFloor,
        random = random,
        chance = chanceOracle,
        events = events
    )
    private val waveSystem: WaveSystem =
        WaveSystem(state, visitorRoster, waveSchedule, doorKeeper, machineUpdates, events)
    private val machineUpdateSystem: MachineUpdateSystem =
        MachineUpdateSystem(state, machineUpdates, chanceOracle, events)
    private val visitorSystem: VisitorSystem = VisitorSystem(
        access = state,
        roster = visitorRoster,
        schedule = waveSchedule,
        steps = visitorSteps,
        wayOut = wayOut,
        chance = chanceOracle,
        events = events
    )
    private val friendSystem: FriendSystem = FriendSystem(
        access = state,
        roster = visitorRoster,
        schedule = waveSchedule,
        steps = visitorSteps,
        tipsyWorkers = tipsyWorkers,
        chance = chanceOracle,
        events = events
    )
    private val catSystem: CatSystem =
        CatSystem(state, visitorRoster, waveSchedule, visitorSteps, chanceOracle, events)
    private val inspectorSystem: InspectorSystem = InspectorSystem(
        access = state,
        roster = visitorRoster,
        schedule = waveSchedule,
        steps = visitorSteps,
        violations = Violations(state, wetFloor, visitorSteps),
        chance = chanceOracle,
        events = events
    )
    private val tipsySystem: TipsySystem = TipsySystem(state, tipsyWorkers, events)
    private val conveyorSystem: ConveyorSystem = ConveyorSystem(state, events)
    private val qaSystem: QaSystem =
        QaSystem(state, qaPostLocator, random, events, chanceOracle, workerConditions, machineConditions)
    private val assignmentSystem: AssignmentSystem =
        AssignmentSystem(state, qaPostLocator, movementStrategyResolver, absentWorkers, events)
    private val recipeBuffers: MachineRecipeBuffers = MachineRecipeBuffers(state)
    private val workerObjectiveSystem: WorkerObjectiveSystem = WorkerObjectiveSystem(
        access = state,
        qaPostLocator = qaPostLocator,
        recipeBuffers = recipeBuffers,
        movementStrategyResolver = movementStrategyResolver,
        random = random,
        events = events,
        machineConditions = machineConditions
    )
    private val productionSystem: ProductionSystem =
        ProductionSystem(state, recipeBuffers, random, events, chanceOracle, workerConditions, machineConditions)
    private val machineRepairSystem: MachineRepairSystem = MachineRepairSystem(state, events)
    private val cleanerSpawnSystem: CleanerSpawnSystem? = cleanerSpawnGate?.let {
        CleanerSpawnSystem(state, random, events, it)
    }
    private val interactionController: InteractionController =
        InteractionController(state, state, state, interactionCatalogProvider, events)
    private val agentSystem: AgentSystem = AgentSystem(
        access = state,
        roster = visitorRoster,
        agents = agents,
        steps = visitorSteps,
        taking = WorkerTaking(state, interactionController, absentWorkers, events),
        chance = chanceOracle,
        events = events
    )
    private val protesterSystem: ProtesterSystem = ProtesterSystem(
        access = state,
        roster = visitorRoster,
        protesters = protesters,
        steps = visitorSteps,
        breaking = MachineBreaking(state, events),
        chance = chanceOracle,
        events = events
    )
    private val absentWorkerSystem: AbsentWorkerSystem =
        AbsentWorkerSystem(state, absentWorkers, wayOut, doorKeeper, events)
    private val beltEndSystem: BeltEndSystem =
        BeltEndSystem(state, beltEnds, absentWorkers, updatingMachines, random, events)
    private val placementSystem: PlacementSystem = PlacementSystem(
        access = state,
        interactions = interactionController,
        absentWorkers = absentWorkers,
        updates = machineUpdates,
        events = events,
        availableUpgradeIds = availableUpgradeIds.toSet(),
        costumesById = costumesById
    )
    private val interactionSystem: InteractionSystem = InteractionSystem(interactionController)
    private val cleanerSystem: CleanerSystem = CleanerSystem(
        access = state,
        movementStrategyResolver = movementStrategyResolver,
        wetFloor = wetFloor,
        interactions = interactionController,
        availability = availability,
        random = random,
        events = events
    )

    private val systemContext = SystemContext()

    /**
     * The per-frame system order. Built once; each system declares its [SimulationPhase] and the
     * schedule runs them phase by phase. The ordering contract — what each phase does and why it
     * sits where it does — lives on [SimulationPhase]. `internal` so `SimulationScheduleTest` can
     * lock the order.
     */
    internal val schedule: SimulationSchedule = SimulationSchedule(
        buildList {
            cleanerSpawnSystem?.let { add(it) }
            add(unitPhaseSystem)
            add(interactionSystem)
            add(wetTileSystem)
            add(leakyBarrelSystem)
            beltSupplyFeeder?.let { add(BeltSupplyFeederSystem(it, placementSystem::trySpawnSuppliedProduct)) }
            add(workerMovementSystem)
            add(waveSystem)
            add(machineUpdateSystem)
            add(visitorSystem)
            add(friendSystem)
            add(catSystem)
            add(inspectorSystem)
            add(agentSystem)
            add(protesterSystem)
            add(absentWorkerSystem)
            add(beltEndSystem)
            add(tipsySystem)
            add(machineRepairSystem)
            add(ProductionBeltIntakeSystem(productionSystem))
            add(productionSystem)
            add(ProductionOutputSystem(productionSystem))
            add(qaSystem)
            add(securitySystem)
            add(conveyorSystem)
            add(workerObjectiveSystem)
            add(cleanerSystem)
            add(RecipeStateCleanupSystem(recipeBuffers))
        }
    )

    val cash: Int
        get() = state.cash

    /** Null until the catalog asset is resident, or when the id is unauthored; callers degrade. */
    fun interactionDefinitionFor(definitionId: String): InteractionDefinition? =
        interactionCatalogProvider()?.find(definitionId)

    private val mutableMachineProductionStates: MutableList<MachineProductionState>
        get() = state.mutableMachineProductionStates
    private val mutableQaInspectionStates: MutableList<QaInspectionState>
        get() = state.mutableQaInspectionStates
    private val mutableMachineRecipeStates: MutableList<MachineRecipeState>
        get() = state.mutableMachineRecipeStates
    private val pendingShipmentEvents: MutableList<ShipmentEvent>
        get() = state.pendingShipmentEvents

    /**
     * A live, read-only view of the placed objects, not a snapshot: cheap to read every frame, but
     * a caller that keeps it past the current tick (a save row, an [com.faultory.core.encounters.EvaluationContext])
     * must take its own `.toList()` copy.
     */
    val placedObjects: List<PlacedShopObject>
        get() = state.placedObjects

    /** Whoever is off the floor is still staff. */
    fun staffing(): RunStaffing = RunStaffing.of(state.placedObjects + absentWorkers.offFloor, machineSpecsById)

    /** A live, read-only view; see [placedObjects] for the snapshot caveat. */
    val activeProducts: List<ShopProduct>
        get() = state.activeProducts

    val machineProductionStates: List<MachineProductionState>
        get() = mutableMachineProductionStates

    val qaInspectionStates: List<QaInspectionState>
        get() = mutableQaInspectionStates

    val machineRecipeStates: List<MachineRecipeState>
        get() = mutableMachineRecipeStates

    fun machineProductionStateFor(machineId: String): MachineProductionState? =
        state.machineProductionStateFor(machineId)

    /** Whether [objectId] is currently running a QA inspection. O(1); asked per machine per frame. */
    fun isInspecting(objectId: String): Boolean = state.isInspecting(objectId)

    /** Whether [productId] is currently being inspected. O(1); asked per product per frame. */
    fun isUnderInspection(productId: String): Boolean = state.isUnderInspection(productId)

    fun machineRecipeStateFor(machineId: String): MachineRecipeState? =
        state.machineRecipeStateFor(machineId)

    /**
     * This floor's full persisted state — [ShopFloorState]'s slice plus the puddle map, the
     * visitors, the updates, the tipsy workers and everyone off the floor, which [ShopFloorState] does
     * not know about. The type this class is seeded from via [snapshot] in the constructor and hands
     * back here are the same, so a save row and a test fixture are always built the same way.
     */
    fun snapshot(): ShopFloorSnapshot = state.snapshot().copy(
        wetTiles = wetFloor.snapshotRows(),
        lesson = chanceOracle.lessonSnapshot(),
        visitors = visitorRoster.snapshot(),
        tipsyWorkers = tipsyWorkers.snapshot { findObjectById(it) != null },
        absentWorkers = absentWorkers.snapshot(),
        machinePasses = absentWorkers.passSnapshot(),
        machineUpdates = machineUpdates.snapshot()
    )

    /** [isShiftStarted] is false during prep, when belt supply and waves do not advance. */
    fun update(
        deltaSeconds: Float,
        workerProfilesById: Map<String, WorkerProfile>,
        isShiftStarted: Boolean = true
    ) {
        systemContext.isShiftStarted = isShiftStarted
        systemContext.deltaSeconds = deltaSeconds
        systemContext.workerProfilesById = workerProfilesById
        schedule.tick(systemContext)
    }

    val wetTiles: Map<TileCoordinate, Float>
        get() = wetFloor.wetTiles.toMap()

    fun isTipsy(workerId: String): Boolean = workerId in tipsyWorkers

    /** The cats that sit somewhere now, by worker id. */
    val sittingCatIds: List<String>
        get() = sittingCats.all.map { it.workerId }

    fun isSitting(workerId: String): Boolean = sittingCats.all.any { it.workerId == workerId }

    /** Whether [workerId] is a visitor with paperwork: a write-up, a form or a machine's papers. */
    fun isWriting(workerId: String): Boolean = inspectors.isWriting(workerId) || agents.isWriting(workerId)

    /** Whether [workerId] is a visitor who breaks a machine now. */
    fun isBreaking(workerId: String): Boolean = protesters.isBreaking(workerId)

    val isAnyoneAbsent: Boolean
        get() = absentWorkers.all.isNotEmpty()

    /** The machines whose operator was taken away and comes back. */
    val waitingMachineIds: Set<String>
        get() = absentWorkers.waitingMachineIds

    /** The machine or box that the cat [workerId] sits on; null when it sits on no unit. */
    fun seatOf(workerId: String): String? = sittingCats.seatOf(workerId)

    /** Whether something keeps [machineId] from working. */
    fun isHalted(machineId: String): Boolean = machineConditions.isHalted(machineId)

    /** Until an update lets [machineId] go on, or null when none stops it. */
    fun updateSecondsLeft(machineId: String): Float? = machineUpdates.secondsLeft(machineId)

    /** Whether [workerId] is at a machine with a cat on it and has nothing else to do. */
    fun isPetting(workerId: String): Boolean {
        val worker = findObjectById(workerId) as? PlacedShopObject.Worker ?: return false
        val machineId = worker.assignedMachineId ?: return false
        return worker.carriedProductId == null && state.isWorkerAtAssignedSlot(worker) &&
            sittingCats.isHalted(machineId)
    }

    /** The waves between their announcement and their start. */
    val announcedWaves: List<LevelWave>
        get() = waveSchedule.waves.filter { visitorRoster.isAwaited(it.id) }

    fun consumeShipmentEvents(): List<ShipmentEvent> {
        return pendingShipmentEvents.toList().also { pendingShipmentEvents.clear() }
    }

    /** Whether any machine started a batch since the last call. */
    fun consumeProductionStart(): Boolean =
        state.hasPendingProductionStart.also { state.hasPendingProductionStart = false }

    fun tryDeductCash(amount: Int, reason: CashFlowReason): Boolean = state.tryDeductCash(amount, reason)

    fun creditCash(amount: Int, reason: CashFlowReason) = state.creditCash(amount, reason)

    fun occupiedTilesFor(placedObject: PlacedShopObject): Set<TileCoordinate> =
        state.occupiedTilesFor(placedObject)

    fun slotPositionsFor(
        placedObject: PlacedShopObject,
        type: MachineSlotType? = null
    ): List<MachineSlotPosition> = state.slotPositionsFor(placedObject, type)

    fun isOccupied(
        tile: TileCoordinate,
        ignoreObjectId: String? = null,
        ignoreProductId: String? = null
    ): Boolean = state.isOccupied(tile, ignoreObjectId, ignoreProductId)

    fun findObjectById(objectId: String): PlacedShopObject? = state.findObjectById(objectId)

    fun workerAnimationState(workerId: String): WorkerAnimationState = state.animationStateFor(workerId)

    fun objectAt(tile: TileCoordinate): PlacedShopObject? = state.objectAtTile(tile)

    fun createObjectId(kind: PlacedShopObjectKind): String = state.createObjectId(kind)

    // --- Command delegators: the rules live in the systems, this class only forwards. Called by
    // the screen controllers and by a headless caller (com.faultory.core.headless) alike. ---

    fun canPlaceObject(
        placedObject: PlacedShopObject,
        ignoreObjectId: String? = null
    ): Boolean = placementSystem.canPlaceObject(placedObject, ignoreObjectId)

    fun placeObject(placedObject: PlacedShopObject): Boolean = placementSystem.placeObject(placedObject)

    /** Every orientation of [catalogId] worth trying at [tile]; see [PlacementSystem.placementCandidates]. */
    fun placementCandidates(
        kind: PlacedShopObjectKind,
        catalogId: String,
        tile: TileCoordinate,
        objectId: String,
        workersById: Map<String, WorkerProfile>
    ): List<PlacedShopObject> = placementSystem.placementCandidates(kind, catalogId, tile, objectId, workersById)

    /** Buys [catalogId] at [kind]'s catalog price and places it at [tile]; see [PlacementSystem.purchaseAndPlace]. */
    fun purchaseAndPlace(
        kind: PlacedShopObjectKind,
        catalogId: String,
        tile: TileCoordinate,
        workersById: Map<String, WorkerProfile>
    ): PurchaseResult = placementSystem.purchaseAndPlace(kind, catalogId, tile, workersById)

    fun rotateMachine(
        machineId: String,
        orientation: Orientation
    ): Boolean = placementSystem.rotateMachine(machineId, orientation)

    fun tryUpgradeObject(
        objectId: String,
        targetCatalogId: String,
        cost: Int
    ): Boolean = placementSystem.tryUpgradeObject(objectId, targetCatalogId, cost)

    /** The catalog price of one unit, or null for an unknown id. */
    fun purchaseCost(
        kind: PlacedShopObjectKind,
        catalogId: String,
        workersById: Map<String, WorkerProfile>
    ): Int? = placementSystem.costFor(kind, catalogId, workersById)

    /** What selling [objectId] would pay; see [PlacementSystem.saleQuote]. */
    fun saleQuote(objectId: String, isShiftStarted: Boolean): Int? =
        placementSystem.saleQuote(objectId, isShiftStarted)

    /** Sells [objectId]; see [PlacementSystem.sell]. */
    fun sell(objectId: String, isShiftStarted: Boolean): Int? = placementSystem.sell(objectId, isShiftStarted)

    /** See [PlacementSystem.repairQuote]. */
    fun repairQuote(machineId: String): Int? = placementSystem.repairQuote(machineId)

    /** See [PlacementSystem.repair]. */
    fun repair(machineId: String): Boolean = placementSystem.repair(machineId)

    /** See [PlacementSystem.costumeOptionsFor]. */
    fun costumeOptionsFor(workerId: String, evaluationContext: EvaluationContext? = null): List<CostumeDefinition> =
        placementSystem.costumeOptionsFor(workerId, evaluationContext)

    /** See [PlacementSystem.putOnCostume]. */
    fun putOnCostume(workerId: String, costumeId: String): Boolean = placementSystem.putOnCostume(workerId, costumeId)

    /** See [PlacementSystem.takeOffCostume]. */
    fun takeOffCostume(workerId: String): Boolean = placementSystem.takeOffCostume(workerId)

    /** Every catalog id [objectId] could upgrade to; see [PlacementSystem.upgradeOptionsFor]. */
    fun upgradeOptionsFor(
        objectId: String,
        workersById: Map<String, WorkerProfile>,
        evaluationContext: EvaluationContext? = null
    ): List<UpgradeOption> = placementSystem.upgradeOptionsFor(objectId, workersById, evaluationContext)

    fun assignWorkerToMachine(
        workerId: String,
        machineId: String,
        workersById: Map<String, WorkerProfile>
    ): WorkerAssignmentResult = assignmentSystem.assignWorkerToMachine(workerId, machineId, workersById)

    /** See [AssignmentSystem.assignWorkerToQa]. */
    fun assignWorkerToQa(
        workerId: String,
        workersById: Map<String, WorkerProfile>,
        postTile: TileCoordinate? = null
    ): WorkerAssignmentResult = assignmentSystem.assignWorkerToQa(workerId, workersById, postTile)

    /** See [AssignmentSystem.assignmentTargetsFor]. */
    fun assignmentTargetsFor(
        workerId: String,
        workersById: Map<String, WorkerProfile>
    ): Set<AssignmentTarget> = assignmentSystem.assignmentTargetsFor(workerId, workersById)

    /** See [AssignmentSystem.autoAssign]. */
    fun autoAssign(workersById: Map<String, WorkerProfile>): Int = assignmentSystem.autoAssign(workersById)

    /** See [AssignmentSystem.hasIdleWorker]. */
    fun hasIdleWorker(): Boolean = assignmentSystem.hasIdleWorker()

    /** See [AssignmentSystem.idleWorkerIds]. */
    fun idleWorkerIds(): List<String> = assignmentSystem.idleWorkerIds()

    /** Every tile beside a belt except a door, free or not. */
    val beltSideTiles: Set<TileCoordinate>
        get() = qaPostLocator.postSites

    /** Whether [tile] is beside a belt, so that dropping a worker on it means a QA post. */
    fun isQaPostSite(tile: TileCoordinate): Boolean = tile in beltSideTiles
}
