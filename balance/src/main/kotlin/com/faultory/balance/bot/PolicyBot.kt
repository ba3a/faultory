package com.faultory.balance.bot

import com.faultory.balance.ShiftPlayer
import com.faultory.core.content.GameContent
import com.faultory.core.content.MachineSlotType
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.PurchaseOffer
import com.faultory.core.content.WorkerProfile
import com.faultory.core.headless.HeadlessLevelSession
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.PurchaseResult
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.WorkerAssignmentResult
import kotlin.math.abs
import kotlin.random.Random

/**
 * Shared machinery for the named bot policies: catalog lookups, staffing, and level-agnostic
 * placement. A subclass only decides *what to buy next* in [decide].
 *
 * **A bot reads only what a player can see.** The sole inputs are the session's public command and
 * read surface ([HeadlessLevelSession.offers], [HeadlessLevelSession.placedObjects],
 * [HeadlessLevelSession.cash], [HeadlessLevelSession.upgradeOptions], the floor's blueprint/grid and
 * its placement rules) plus the content catalog. No RNG state, defect roll or other seed is read.
 * `BotIsolationTest` locks this.
 *
 * Randomness comes from one [Random] built from the run [seed], used to break ties between
 * equally good tiles and for a choice that a style leaves to luck, so the same (bot, level, seed) always plays the same shift.
 */
abstract class PolicyBot(private val content: GameContent, seed: Long) : ShiftPlayer {

    protected val random = Random(seed xor SEED_SALT)

    protected val workersById: Map<String, WorkerProfile> = content.shopCatalog.workers.associateBy { it.id }
    protected val machinesById: Map<String, MachineSpec> = content.shopCatalog.machines.associateBy { it.id }
    private val saleValueById: Map<String, Int> = content.shopCatalog.products.associate { it.id to it.saleValue }

    private var orderedTiles: List<TileCoordinate>? = null
    private val placementFailedAt = HashMap<String, Int>()
    private val upgradeFailedAt = HashMap<String, Int>()
    private val assignFailedAt = HashMap<String, Float>()

    final override fun act(session: HeadlessLevelSession) {
        assignIdleWorkers(session)
        repeat(MAX_ACTIONS_PER_DECISION) {
            if (!decide(session)) {
                // Nothing useful left to build; during prep no more cash can arrive.
                session.startShift()
                return
            }
            assignIdleWorkers(session)
        }
    }

    /** Takes at most one purchase/upgrade. Returns true when it did something and may act again. */
    protected abstract fun decide(session: HeadlessLevelSession): Boolean

    // --- reads ---

    protected fun machines(session: HeadlessLevelSession): List<PlacedShopObject.Machine> =
        session.placedObjects.filterIsInstance<PlacedShopObject.Machine>()

    protected fun workers(session: HeadlessLevelSession): List<PlacedShopObject.Worker> =
        session.placedObjects.filterIsInstance<PlacedShopObject.Worker>()

    protected fun specOf(machine: PlacedShopObject.Machine): MachineSpec? = machinesById[machine.catalogId]

    /** Producers that need nothing but an operator (no input products from other machines). */
    protected fun isRawProducer(spec: MachineSpec): Boolean =
        spec.type == MachineType.PRODUCER && spec.recipe?.inputs?.isEmpty() == true

    protected fun machineOffers(session: HeadlessLevelSession, type: MachineType): List<MachineSpec> =
        session.offers()
            .filter { it.kind == PlacedShopObjectKind.MACHINE }
            .mapNotNull { machinesById[it.catalogId] }
            .filter { it.type == type && (type != MachineType.PRODUCER || isRawProducer(it)) }

    protected fun workerOffers(session: HeadlessLevelSession): List<WorkerProfile> =
        session.offers()
            .filter(PurchaseOffer::isWorker)
            .mapNotNull { workersById[it.catalogId] }

    /** Every offered machine, whatever its type or inputs. */
    protected fun allMachineOffers(session: HeadlessLevelSession): List<MachineSpec> =
        session.offers()
            .filter { it.kind == PlacedShopObjectKind.MACHINE }
            .mapNotNull { machinesById[it.catalogId] }

    /** Coins of good product per second a producer yields, ignoring its operator. */
    protected fun goodCoinRate(spec: MachineSpec): Double {
        val recipe = spec.recipe ?: return 0.0
        val sale = saleValueById[recipe.outputProductId] ?: 0
        return sale * (1.0 - recipe.defectChance) / recipe.durationSeconds
    }

    // --- staffing ---

    /** Human-operated machines with no worker assigned to them, and none who was taken away and comes back. */
    protected fun unstaffedMachines(session: HeadlessLevelSession): List<PlacedShopObject.Machine> {
        val staffed = workers(session).mapNotNullTo(HashSet()) { it.assignedMachineId } + session.waitingMachineIds
        return machines(session).filter { m ->
            val spec = specOf(m)
            spec != null && spec.requiresOperator() && m.id !in staffed
        }
    }

    private fun idleWorkers(session: HeadlessLevelSession): List<PlacedShopObject.Worker> =
        workers(session).filter { w ->
            !w.isSpawned && w.assignedMachineId == null && w.qaPostTile == null
        }

    /** The cheapest offered worker who can operate [spec], or null when none is offered. */
    protected fun cheapestOperatorFor(session: HeadlessLevelSession, spec: MachineSpec): WorkerProfile? =
        workerOffers(session)
            .filter { spec.canAcceptOperator(it, workersById) }
            .minByOrNull { it.hireCost }

    private fun assignIdleWorkers(session: HeadlessLevelSession) {
        val needy = unstaffedMachines(session).toMutableList()
        for (worker in idleWorkers(session)) {
            val profile = workersById[worker.catalogId] ?: continue
            val target = needy.firstOrNull { m ->
                val spec = specOf(m) ?: return@firstOrNull false
                spec.canAcceptOperator(profile, workersById) && !recentlyFailed(session, worker.id, m.id)
            } ?: continue
            when (session.assignToMachine(worker.id, target.id)) {
                is WorkerAssignmentResult.Success -> needy -= target
                is WorkerAssignmentResult.Failure ->
                    assignFailedAt["${worker.id}:${target.id}"] = session.elapsedSeconds
            }
        }
    }

    private fun recentlyFailed(session: HeadlessLevelSession, workerId: String, machineId: String): Boolean {
        val failedAt = assignFailedAt["$workerId:$machineId"] ?: return false
        return session.elapsedSeconds - failedAt < ASSIGN_RETRY_SECONDS
    }

    /** Result of [ensureStaffed]. */
    protected enum class Staffing { OK, HIRED, WAITING }

    /**
     * Hires an operator when more machines need one than there are idle workers. [WAITING] means the
     * hire is needed but not yet affordable (or not offered): the caller should save, not spend.
     */
    protected fun ensureStaffed(session: HeadlessLevelSession): Staffing {
        val needy = unstaffedMachines(session)
        val needySpecs = needy.mapNotNull(::specOf)
        val available = idleWorkers(session).count { worker ->
            val profile = workersById[worker.catalogId] ?: return@count false
            needySpecs.any { it.canAcceptOperator(profile, workersById) }
        }
        if (needy.size <= available) return Staffing.OK
        val hire = needy.mapNotNull { m -> specOf(m)?.let { cheapestOperatorFor(session, it) } }
            .minByOrNull { it.hireCost } ?: return Staffing.OK
        if (session.cash < hire.hireCost) return Staffing.WAITING
        return if (buy(session, PlacedShopObjectKind.WORKER, hire.id)) Staffing.HIRED else Staffing.OK
    }

    /** Cash to hold back so a purchased human-operated machine can be staffed straight away. */
    protected fun operatorReserve(session: HeadlessLevelSession, spec: MachineSpec): Int =
        if (spec.requiresOperator()) cheapestOperatorFor(session, spec)?.hireCost ?: 0 else 0

    // --- commands ---

    /**
     * Buys [catalogId] on the first free tile of [preferred]. Without it, machines go near the belt
     * and workers far from it. False when nothing fits or the purchase failed.
     */
    protected fun buy(
        session: HeadlessLevelSession,
        kind: PlacedShopObjectKind,
        catalogId: String,
        preferred: List<TileCoordinate>? = null
    ): Boolean {
        val signature = session.placedObjects.size
        if (placementFailedAt[catalogId] == signature) return false
        // Workers go far from the belt so they do not crowd the operator and QA slots machines need.
        val tiles = preferred ?: tilesNearestBeltFirst(session)
            .let { if (kind == PlacedShopObjectKind.MACHINE) it else it.asReversed() }
        val tile = tiles.firstOrNull { fits(session, kind, catalogId, it) }
        if (tile == null) {
            placementFailedAt[catalogId] = signature
            return false
        }
        return session.buyAndPlace(kind, catalogId, tile) is PurchaseResult.Success
    }

    /** Whether [catalogId] can stand on [tile] and do its job there. */
    protected fun fits(
        session: HeadlessLevelSession,
        kind: PlacedShopObjectKind,
        catalogId: String,
        tile: TileCoordinate
    ): Boolean {
        val floor = session.shopFloor
        val candidates = floor.placementCandidates(kind, catalogId, tile, PROBE_ID, workersById)
        val placed = candidates.firstOrNull(floor::canPlaceObject) ?: return false
        // An operator standing on the belt would stop everything behind them.
        val operatorSlots = floor.slotPositionsFor(placed, MachineSlotType.OPERATOR)
        return operatorSlots.none { it.accessTile in floor.grid.beltTiles }
    }

    /** Upgrades [objectId] to [targetCatalogId]; remembers a refusal until the floor changes. */
    protected fun upgrade(session: HeadlessLevelSession, objectId: String, targetCatalogId: String): Boolean {
        val key = "$objectId:$targetCatalogId"
        val signature = session.placedObjects.size
        if (upgradeFailedAt[key] == signature) return false
        val done = session.upgrade(objectId, targetCatalogId)
        if (!done) upgradeFailedAt[key] = signature
        return done
    }

    /**
     * Floor tiles ordered nearest-belt first (machines work the belt), ties broken by the seeded
     * shuffle so the layout varies with the seed but never within it. Computed once per level.
     */
    protected fun tilesNearestBeltFirst(session: HeadlessLevelSession): List<TileCoordinate> {
        orderedTiles?.let { return it }
        val grid = session.shopFloor.grid
        val belts = grid.beltTiles
        val all = buildList {
            for (x in grid.floor.xRange) for (y in grid.floor.yRange) {
                val tile = TileCoordinate(x, y)
                if (tile !in belts) add(tile)
            }
        }.shuffled(random)
        val ordered = all.sortedBy { tile -> beltDistance(belts, tile) }
        orderedTiles = ordered
        return ordered
    }

    protected fun beltDistance(belts: Set<TileCoordinate>, tile: TileCoordinate): Int =
        belts.minOfOrNull { abs(it.x - tile.x) + abs(it.y - tile.y) } ?: 0

    private companion object {
        const val SEED_SALT = 0x5EED_B07L
        const val MAX_ACTIONS_PER_DECISION = 8
        const val ASSIGN_RETRY_SECONDS = 10f
        const val PROBE_ID = "bot-probe"
    }
}

private val PurchaseOffer.isWorker: Boolean get() = kind == PlacedShopObjectKind.WORKER
