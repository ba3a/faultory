package com.faultory.balance.bot

import com.faultory.core.content.FaultyProductStrategy
import com.faultory.core.content.FixtureProfile
import com.faultory.core.content.GameContent
import com.faultory.core.content.LevelWave
import com.faultory.core.content.MachineSlotType
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.WaveContent
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.headless.HeadlessLevelSession
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.manhattanDistanceTo
import kotlin.math.abs
import kotlin.math.ceil

/** What a level teaches: how to counter its waves, or else the newest mechanic among the things it offers. */
private enum class Lesson { QUALITY, SECURITY, AUTOMATION, ASSEMBLY, COUNTER }

/** How much of its level's lesson a [LessonBot] knows. */
enum class LessonStyle {
    /** Has the counter in place before the first wave. */
    KNOWS,

    /** Learns from the first wave and then buys one counter. Without waves it plays like [KNOWS]. */
    REACTS,
    IGNORES
}

/**
 * Tier 3. A fixed, sensible build order: the parts chain, then quality gates, guards and cameras,
 * and producers for the rest of the money. A bot that ignores the lesson plays the same way and leaves
 * out only what the level teaches:
 *
 * - quality: no QA;
 * - security: no guards and no cameras;
 * - automation: no automatic producers and no upgrades;
 * - assembly: no machine that consumes parts, so only simple producers;
 * - counter, on a level with waves: nothing against the visitors. The three styles share the plan for
 *   producers and gates there, and differ in nothing but the counter.
 *
 * Where inspectors come, the counter is the gate itself: a bot that knows the lesson has one that
 * keeps faulty products off the floor, and nothing else. The others have one that does not, and the
 * one that learns from the first wave adds a leaky barrel to it. Against agents, the one that knows
 * dresses every operator in a costume, and the one that learns dresses one of them. Against
 * protesters the counter is a scrap robot for every machine that a wave can break. Against updates it
 * is machines with operators, beside the automatic ones that all styles buy. All styles repair
 * what breaks, the dearest machine first.
 */
class LessonBot(content: GameContent, seed: Long, private val style: LessonStyle) :
    PolicyBot(content, seed) {

    private class Purchase(val cost: Int, val buy: () -> Boolean)

    /** The item against the visitors of a level. [tiles] are the places for it, the best first. */
    private class Counter(
        val kind: PlacedShopObjectKind,
        val catalogId: String,
        val cost: Int,
        /** How many hold off the largest wave. */
        val needed: Int,
        val owned: Int,
        val tiles: List<TileCoordinate>
    )

    private var lesson: Lesson? = null
    private var clusteredTiles: List<TileCoordinate>? = null
    private var shippingTiles: List<TileCoordinate>? = null

    private val visitorsById = content.visitorCatalog.visitors.associateBy { it.id }

    override fun decide(session: HeadlessLevelSession): Boolean {
        if (repairOne(session)) return true
        val lateCounter =
            if (style == LessonStyle.REACTS && hasSeenWave(session)) {
                lateCounterPurchase(session) ?: lateCostumePurchase(session)
            } else null
        if (lateCounter != null) return afford(session, lateCounter)
        return when (ensureStaffed(session)) {
            Staffing.HIRED -> true
            Staffing.WAITING -> false
            Staffing.OK -> session.shiftProgress <= BUY_CUTOFF && build(session)
        }
    }

    private fun repairOne(session: HeadlessLevelSession): Boolean = machines(session)
        .mapNotNull { machine -> session.repairQuote(machine.id)?.let { machine to it } }
        .filter { (_, price) -> price <= session.cash }
        .maxByOrNull { (_, price) -> price }
        ?.let { (machine, _) -> session.repair(machine.id) } == true

    /** The next step of the build order. False while saving for it, or when nothing is left. */
    private fun build(session: HeadlessLevelSession): Boolean {
        val lesson = lesson ?: lessonOf(session).also { lesson = it }
        val fixture = fixturePurchase(session, lesson)
        return when {
            fixture != null -> afford(session, fixture)
            practises(lesson, Lesson.AUTOMATION) && upgradeOne(session) -> true
            practises(lesson, Lesson.ASSEMBLY) -> false
            else -> producerPurchase(session, allowAutomatic = uses(lesson, Lesson.AUTOMATION))
                ?.let { afford(session, it) } == true
        }
    }

    /** What must stand before the money goes to plain producers: the parts chain, gates, security. */
    private fun fixturePurchase(session: HeadlessLevelSession, lesson: Lesson): Purchase? =
        (if (practises(lesson, Lesson.ASSEMBLY)) assemblyPurchase(session) else null)
            ?: (if (uses(lesson, Lesson.QUALITY)) gatePurchase(session) else null)
            ?: when {
                lesson == Lesson.COUNTER ->
                    if (style == LessonStyle.KNOWS) counterPurchase(session) ?: costumePurchase(session) else null
                uses(lesson, Lesson.SECURITY) -> securityPurchase(session)
                else -> null
            }

    /** Both styles use what the level does not teach; only 'lesson' uses what it does. */
    private fun uses(lesson: Lesson, topic: Lesson) = style != LessonStyle.IGNORES || lesson != topic

    private fun practises(lesson: Lesson, topic: Lesson) = style != LessonStyle.IGNORES && lesson == topic

    private fun afford(session: HeadlessLevelSession, purchase: Purchase): Boolean =
        session.cash >= purchase.cost && purchase.buy()

    private fun lessonOf(session: HeadlessLevelSession): Lesson {
        val offered = allMachineOffers(session)
        return when {
            session.waves.isNotEmpty() -> Lesson.COUNTER
            offered.any { !it.recipe?.inputs.isNullOrEmpty() } -> Lesson.ASSEMBLY
            offered.any { it.type == MachineType.PRODUCER && it.manuality == Manuality.AUTOMATIC } ->
                Lesson.AUTOMATION
            offered.any { it.type == MachineType.SECURITY_CAMERA } -> Lesson.SECURITY
            else -> Lesson.QUALITY
        }
    }

    private fun owned(session: HeadlessLevelSession, type: MachineType): List<PlacedShopObject.Machine> =
        machines(session).filter { specOf(it)?.type == type }

    private fun purchase(
        session: HeadlessLevelSession,
        spec: MachineSpec,
        preferred: List<TileCoordinate>? = null
    ): Purchase = Purchase(spec.installCost + operatorReserve(session, spec)) {
        buy(session, PlacedShopObjectKind.MACHINE, spec.id, preferred)
    }

    /** The assembler first, then the makers of the parts it lacks, beside the belt that feeds it. */
    private fun assemblyPurchase(session: HeadlessLevelSession): Purchase? {
        val offered = allMachineOffers(session)
        val assembler = offered.firstOrNull { !it.recipe?.inputs.isNullOrEmpty() } ?: return null
        val built = machines(session).firstOrNull { it.catalogId == assembler.id }
            ?: return purchase(session, assembler)
        val madeHere = offered.filter { isRawProducer(it) }
        val needed = assembler.recipe?.inputs.orEmpty().map { it.productId }
        for (productId in needed) {
            val maker = madeHere.firstOrNull { it.recipe?.outputProductId == productId } ?: continue
            if (machines(session).count { it.catalogId == maker.id } >= PART_MAKERS) continue
            return purchase(session, maker, tilesBesideFeeder(session, built))
        }
        return null
    }

    /** Free tiles along the belt that ends at [assembler]'s input, nearest the input first. */
    private fun tilesBesideFeeder(
        session: HeadlessLevelSession,
        assembler: PlacedShopObject.Machine
    ): List<TileCoordinate> {
        val inputs = session.shopFloor.slotPositionsFor(assembler, MachineSlotType.BELT_INPUT).map { it.accessTile }
        val grid = session.shopFloor.grid
        val feeder = grid.orderedBeltPaths.firstOrNull { it.lastOrNull() in inputs }.orEmpty()
        return feeder.asReversed()
            .flatMap(grid::orthogonalNeighbors)
            .filter { it !in grid.beltTiles }
    }

    private fun gatePurchase(session: HeadlessLevelSession): Purchase? {
        val producers = owned(session, MachineType.PRODUCER)
        if (producers.isEmpty()) return null
        val gates = owned(session, MachineType.QA).size
        if (gates >= MAX_GATES || (gates > 0 && producers.size < gates * PRODUCERS_PER_GATE)) return null
        val products = allMachineOffers(session).mapNotNull { it.producedProductId() }.toSet()
        val gate = allMachineOffers(session)
            .filter { spec -> spec.type == MachineType.QA && products.all(spec::acceptsProduct) }
            .filter { inspectorBehaviour(session) == null || isTidy(it) == (style == LessonStyle.KNOWS) }
            .maxByOrNull { it.qaProfile?.detectionAccuracy ?: 0f }
            ?: return null
        return purchase(session, gate, tilesNearShippingFirst(session))
    }

    /** Whether [gate] keeps faulty products off the floor. */
    private fun isTidy(gate: MachineSpec): Boolean =
        gate.qaProfile?.faultyProductStrategy != FaultyProductStrategy.PUT_ON_FREE_TILE

    /**
     * A gate near the exit sees every product, wherever it joined the belt. It stands a few tiles
     * back, so a guard the belt carries to the end can still step off.
     */
    private fun tilesNearShippingFirst(session: HeadlessLevelSession): List<TileCoordinate> = shippingTiles ?: run {
        val grid = session.shopFloor.grid
        val exits = grid.orderedBeltPaths.mapNotNull { it.lastOrNull() }.filter(grid::isShippingEdge)
        tilesNearestBeltFirst(session)
            .sortedBy { tile -> exits.minOfOrNull { abs(it.x - GATE_SETBACK - tile.x) + abs(it.y - tile.y) } ?: 0 }
            .also { shippingTiles = it }
    }

    /** As many counters as the largest wave needs, once there are producers for it to disturb. */
    private fun counterPurchase(session: HeadlessLevelSession): Purchase? {
        if (owned(session, MachineType.PRODUCER).size < PRODUCERS_BEFORE_COUNTER) return null
        val counter = counterOf(session)?.takeIf { it.owned < it.needed } ?: return null
        return Purchase(counter.cost) { buy(session, counter.kind, counter.catalogId, counter.tiles) }
    }

    /** A costume for each operator, as soon as they have a machine. */
    private fun costumePurchase(session: HeadlessLevelSession): Purchase? =
        undressedOperators(session).firstOrNull()?.let { dress(session, it) }

    /** Who has just seen agents take a worker dresses one operator, whoever that is. */
    private fun lateCostumePurchase(session: HeadlessLevelSession): Purchase? {
        if (workers(session).any { it.costumeId != null }) return null
        val operators = undressedOperators(session)
        val costs = operators.firstOrNull()?.let { session.costumeOptions(it.id).firstOrNull() }?.price ?: return null
        return Purchase(costs) { dress(session, operators.random(random))?.buy?.invoke() == true }
    }

    private fun dress(session: HeadlessLevelSession, worker: PlacedShopObject.Worker): Purchase? =
        session.costumeOptions(worker.id).firstOrNull()?.let { costume ->
            Purchase(costume.price) { session.putOnCostume(worker.id, costume.id) }
        }

    /** Empty on a level without agents. */
    private fun undressedOperators(session: HeadlessLevelSession): List<PlacedShopObject.Worker> {
        val agents = session.waves.maxOfOrNull { wave -> visitorsIn(wave) { it is VisitorBehaviour.TakeAway } } ?: 0
        if (agents == 0) return emptyList()
        return workers(session)
            .filter { it.assignedMachineId != null && session.costumeOptions(it.id).isNotEmpty() }
    }

    private fun hasSeenWave(session: HeadlessLevelSession): Boolean {
        val firstStart = session.waves.firstOrNull()?.startSeconds ?: return false
        return session.elapsedSeconds >= firstStart + REACTION_SECONDS
    }

    /** The one counter of a player who has just seen what a wave does, somewhere near the right place. */
    private fun lateCounterPurchase(session: HeadlessLevelSession): Purchase? {
        val counter = counterOf(session)?.takeIf { it.owned == 0 } ?: return null
        return Purchase(counter.cost) {
            val best = counter.tiles.firstOrNull { fits(session, counter.kind, counter.catalogId, it) }
            val near = tilesNearestBeltFirst(session)
                .filter { best != null && it.manhattanDistanceTo(best) <= GUESS_TILES }
                .shuffled(random)
            buy(session, counter.kind, counter.catalogId, near)
        }
    }

    /**
     * What holds off the visitors here: a guard for each friend, a box for each cat, a scrap robot for
     * each machine that protesters can break, a machine with an operator for each one that an update
     * stops at a time, or a leaky barrel.
     */
    private fun counterOf(session: HeadlessLevelSession): Counter? {
        val friends = session.waves.maxOf { wave -> visitorsIn(wave) { it is VisitorBehaviour.HandOut } }
        val cats = session.waves.maxOf { wave -> visitorsIn(wave) { it is VisitorBehaviour.SitAround } }
        val breakages = session.waves.maxOf(::breakagesOf)
        return when {
            friends > 0 -> cheapestGuard(session)?.let {
                val guards = roamingGuards(session)
                Counter(PlacedShopObjectKind.WORKER, it.id, it.hireCost, friends, guards, guardTiles(session))
            }
            cats > 0 -> boxOffer(session)?.let {
                val boxes = machines(session).count { machine -> machine.catalogId == it.id }
                Counter(PlacedShopObjectKind.MACHINE, it.id, it.installCost, cats, boxes, doorwayTiles(session))
            }
            breakages > 0 -> decoyOffer(session)?.let {
                val decoys = machines(session).count { machine -> machine.catalogId == it.id }
                Counter(PlacedShopObjectKind.MACHINE, it.id, it.installCost, breakages, decoys, doorwayTiles(session))
            }
            hasUpdates(session) -> operatedProducerOffer(session)?.let {
                val cost = it.installCost + operatorReserve(session, it)
                val operated = owned(session, MachineType.PRODUCER).size - plannedProducers(session)
                val tiles = clusteredTiles(session)
                Counter(PlacedShopObjectKind.MACHINE, it.id, cost, stoppedAtOnce(session), operated, tiles)
            }
            // Whoever knows the lesson has the right gate, and needs no barrel.
            inspectorBehaviour(session) == null || style == LessonStyle.KNOWS -> null
            else -> barrelOffer(session)?.let {
                val barrels = machines(session).count { machine -> machine.catalogId == it.id }
                Counter(PlacedShopObjectKind.MACHINE, it.id, it.installCost, 1, barrels, cornerTiles(session))
            }
        }
    }

    private fun hasUpdates(session: HeadlessLevelSession): Boolean =
        session.waves.any { it.content is WaveContent.MachineUpdate }

    /** The most producers of the plan that updates can stop at a time: a group of each that runs then. */
    private fun stoppedAtOnce(session: HeadlessLevelSession): Int {
        val updates = session.waves.mapNotNull { wave ->
            (wave.content as? WaveContent.MachineUpdate)?.let { wave.startSeconds to it }
        }
        return updates.maxOf { (start, _) ->
            updates
                .filter { (from, update) -> start >= from && start < from + update.groupCount * update.secondsPerGroup }
                .sumOf { (_, update) -> ceil(MAX_PRODUCERS.toFloat() / update.groupCount).toInt() }
        }.coerceAtMost(MAX_PRODUCERS)
    }

    private fun operatedProducerOffer(session: HeadlessLevelSession): MachineSpec? =
        machineOffers(session, MachineType.PRODUCER).firstOrNull { it.requiresOperator() }

    /** The producers that every style buys. Where updates come, one with an operator is a counter. */
    private fun plannedProducers(session: HeadlessLevelSession): Int = owned(session, MachineType.PRODUCER)
        .count { !hasUpdates(session) || specOf(it)?.requiresOperator() != true }

    private fun boxOffer(session: HeadlessLevelSession): MachineSpec? =
        allMachineOffers(session).firstOrNull { it.fixtureProfile is FixtureProfile.CardboardBox }

    private fun decoyOffer(session: HeadlessLevelSession): MachineSpec? =
        allMachineOffers(session).firstOrNull { it.fixtureProfile is FixtureProfile.Decoy }

    private fun barrelOffer(session: HeadlessLevelSession): MachineSpec? =
        allMachineOffers(session).firstOrNull { it.fixtureProfile is FixtureProfile.LeakyBarrel }

    private fun inspectorBehaviour(session: HeadlessLevelSession): VisitorBehaviour.Inspect? = session.waves
        .flatMap { wave -> (wave.content as? WaveContent.Visitors)?.groups.orEmpty() }
        .firstNotNullOfOrNull { visitorsById[it.kindId]?.behaviour as? VisitorBehaviour.Inspect }

    /** Around the corner of the floor that is farthest from the belts, a step away from the walls. */
    private fun cornerTiles(session: HeadlessLevelSession): List<TileCoordinate> {
        val grid = session.shopFloor.grid
        val floor = grid.floor
        val corner = listOf(floor.x + CORNER_CLEARANCE, floor.maxX - CORNER_CLEARANCE)
            .flatMap { x ->
                listOf(floor.y + CORNER_CLEARANCE, floor.maxY - CORNER_CLEARANCE).map { y -> TileCoordinate(x, y) }
            }
            .maxBy { beltDistance(grid.beltTiles, it) }
        return tilesNearestBeltFirst(session).sortedBy { it.manhattanDistanceTo(corner) }
    }

    private fun visitorsIn(wave: LevelWave, isOfKind: (VisitorBehaviour?) -> Boolean): Int =
        when (val content = wave.content) {
            is WaveContent.Visitors -> content.groups
                .filter { isOfKind(visitorsById[it.kindId]?.behaviour) }
                .sumOf { it.count }
            is WaveContent.MachineUpdate -> 0
        }

    /** How many machines the protesters of [wave] break before they have had enough. */
    private fun breakagesOf(wave: LevelWave): Int = when (val content = wave.content) {
        is WaveContent.Visitors -> content.groups.sumOf { group ->
            val behaviour = visitorsById[group.kindId]?.behaviour as? VisitorBehaviour.BreakMachines
            group.count * (behaviour?.machineLimit ?: 0)
        }
        is WaveContent.MachineUpdate -> 0
    }

    /** Near the doors, so that a visitor sees the item first, but with room to walk past it. */
    private fun doorwayTiles(session: HeadlessLevelSession): List<TileCoordinate> {
        val doors = session.shopFloor.grid.doorTiles
        return tilesNearestBeltFirst(session)
            .sortedBy { tile -> abs(doors.minOf { it.manhattanDistanceTo(tile) } - DOOR_CLEARANCE) }
    }

    private fun cheapestGuard(session: HeadlessLevelSession): WorkerProfile? = workerOffers(session)
        .filter { it.profileFor(WorkerRole.SECURITY) != null }
        .minByOrNull { it.hireCost }

    private fun roamingGuards(session: HeadlessLevelSession): Int = workers(session).count {
        it.assignedMachineId == null && workersById[it.catalogId]?.profileFor(WorkerRole.SECURITY) != null
    }

    /** Among the producers, but away from the belt: a guard it carries off cannot walk back against it. */
    private fun guardTiles(session: HeadlessLevelSession): List<TileCoordinate> = clusteredTiles(session)
        .filter { beltDistance(session.shopFloor.grid.beltTiles, it) >= GUARD_BELT_CLEARANCE }

    /** A camera and guards, once there are human operators to watch. */
    private fun securityPurchase(session: HeadlessLevelSession): Purchase? {
        val operated = owned(session, MachineType.PRODUCER).count { specOf(it)?.requiresOperator() == true }
        if (operated < OPERATORS_BEFORE_SECURITY) return null
        val guard = cheapestGuard(session) ?: return null
        val camera = allMachineOffers(session).firstOrNull { it.type == MachineType.SECURITY_CAMERA }
        if (camera != null && owned(session, MachineType.SECURITY_CAMERA).isEmpty()) {
            return purchase(session, camera)
        }
        if (roamingGuards(session) >= ROAMING_GUARDS) return null
        return Purchase(guard.hireCost) {
            buy(session, PlacedShopObjectKind.WORKER, guard.id, guardTiles(session))
        }
    }

    private fun producerPurchase(session: HeadlessLevelSession, allowAutomatic: Boolean): Purchase? {
        if (plannedProducers(session) >= MAX_PRODUCERS) return null
        return machineOffers(session, MachineType.PRODUCER)
            .filter { if (hasUpdates(session)) !it.requiresOperator() else allowAutomatic || it.requiresOperator() }
            .map { it to purchase(session, it, clusteredTiles(session)) }
            .maxByOrNull { (spec, purchase) -> goodCoinRate(spec) / purchase.cost }
            ?.second
    }

    /**
     * Beside the middle of the belts, every other column: producers close together are quick to
     * guard, and the gaps between them leave the operators a way out.
     */
    private fun clusteredTiles(session: HeadlessLevelSession): List<TileCoordinate> = clusteredTiles ?: run {
        val grid = session.shopFloor.grid
        val middle = grid.floor.x + grid.floor.width / 2
        tilesNearestBeltFirst(session)
            .filter { it.x % 2 == 0 }
            .sortedWith(compareBy({ beltDistance(grid.beltTiles, it) }, { abs(it.x - middle) }))
            .also { clusteredTiles = it }
    }

    private fun upgradeOne(session: HeadlessLevelSession): Boolean =
        machines(session).any { machine ->
            session.upgradeOptions(machine.id)
                .filter { it.cost <= session.cash }
                .any { upgrade(session, machine.id, it.targetCatalogId) }
        }

    private companion object {
        /** Nothing is bought in the last stretch: it could not earn its price back. */
        const val BUY_CUTOFF = 0.7f
        const val MAX_PRODUCERS = 8
        const val MAX_GATES = 1
        const val PRODUCERS_PER_GATE = 4
        const val PART_MAKERS = 1
        const val GATE_SETBACK = 4
        const val OPERATORS_BEFORE_SECURITY = 2
        const val PRODUCERS_BEFORE_COUNTER = 2
        const val ROAMING_GUARDS = 5
        const val GUARD_BELT_CLEARANCE = 3
        const val DOOR_CLEARANCE = 3
        const val CORNER_CLEARANCE = 2

        /** How long after the start of the first wave a player understands it. */
        const val REACTION_SECONDS = 20f

        /** How far from the best place such a player puts the counter. */
        const val GUESS_TILES = 8
    }
}
