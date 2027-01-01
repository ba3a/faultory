package com.faultory.core.tutorial

import com.faultory.core.content.FixtureProfile
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.PurchaseOffer
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.screens.shopfloor.BankEntry
import com.faultory.core.screens.shopfloor.bankCardPrice
import com.faultory.core.shop.AssignmentTarget
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.shop.ShopProductState
import com.faultory.core.shop.TileCoordinate

/**
 * Whether each [HintSituation] holds, and what it is about. Affordability, eligibility and valid
 * targets are the answers of the floor and the bank; no rule is decided here.
 */
internal class HintSituations(
    private val world: HintWorld,
    private val ui: HintUiState
) {
    private val floor get() = world.shopFloor

    /** A batch was spoiled this shift; the product may be gone before a guard is hired. */
    var isSabotageSeen = false

    /** What [hint] points at, or null while its situation does not hold. */
    fun marksFor(hint: HintDefinition): List<HintMark>? =
        match(hint.situation)?.marks(hint.target)?.takeIf { it.isNotEmpty() }

    private data class Match(
        val workerId: String? = null,
        val unitId: String? = null,
        val cards: List<PurchaseOffer> = emptyList(),
        val tiles: List<TileCoordinate> = emptyList()
    ) {
        fun marks(target: HintTarget): List<HintMark> = when (target) {
            HintTarget.CARDS -> cards.map(HintMark::Card)
            HintTarget.FREE_TILES -> tiles.map(HintMark::Tile)
            HintTarget.TILES_AND_CARDS -> tiles.map(HintMark::Tile) + cards.map(HintMark::Card)
            HintTarget.WORKER -> listOfNotNull(workerId).map(HintMark::Placed)
            HintTarget.WORKER_THEN_MACHINE -> listOfNotNull(workerId, unitId).map(HintMark::Placed)
            HintTarget.UNIT -> listOfNotNull(unitId).map(HintMark::Placed)
            HintTarget.AUTO_ASSIGN_BUTTON -> listOf(HintMark.AutoAssignButton)
            HintTarget.QUALITY_METER -> listOf(HintMark.QualityMeter)
        }
    }

    private fun match(situation: HintSituation): Match? = when (situation) {
        HintSituation.NO_PRODUCER_PLACED -> noProducer()
        HintSituation.CARD_SELECTED -> cardSelected()
        HintSituation.MACHINE_WITHOUT_WORKER -> machineWithoutWorker()
        HintSituation.IDLE_WORKER_AND_UNSTAFFED_MACHINE -> idleWorkerFor(unstaffedMachines())
        HintSituation.FAULTY_PRODUCT_WITHOUT_QA -> faultyWithoutQa()
        HintSituation.SEVERAL_IDLE_WORKERS -> Match().takeIf { floor.idleWorkerIds().size > 1 }
        HintSituation.QUALITY_BELOW_THRESHOLD -> Match().takeIf { ui.isQualityBelowThreshold }
        HintSituation.SABOTAGE_WITHOUT_GUARD -> sabotageWithoutGuard()
        HintSituation.CAMERA_WITHOUT_OPERATOR ->
            idleWorkerFor(unstaffedMachines().filter { specOf(it)?.type == MachineType.SECURITY_CAMERA })
        HintSituation.UPGRADE_AFFORDABLE -> upgradeAffordable()
        HintSituation.MACHINE_LACKS_INPUT -> machineLacksInput()
        HintSituation.CAT_WITHOUT_BOX,
        HintSituation.WORKER_TAKEN,
        HintSituation.MACHINE_BROKEN -> matchVisit(situation)
    }

    /** The situations that visitors bring about. */
    private fun matchVisit(situation: HintSituation): Match? = when (situation) {
        HintSituation.CAT_WITHOUT_BOX -> catWithoutBox()
        HintSituation.WORKER_TAKEN -> workerTaken()
        HintSituation.MACHINE_BROKEN -> machineBroken()
        else -> null
    }

    private fun noProducer(): Match? {
        if (machines().any { specOf(it)?.type == MachineType.PRODUCER }) return null
        return Match(cards = machineCards { it.type == MachineType.PRODUCER })
    }

    private fun cardSelected(): Match? {
        val card = ui.selectedCard?.takeIf(::isAffordable) ?: return null
        val tiles = floor.beltSideTiles.filter { tile ->
            floor.placementCandidates(card.kind, card.catalogId, tile, PROBE_ID, world.workersById)
                .any(floor::canPlaceObject)
        }
        return Match(tiles = tiles)
    }

    private fun machineWithoutWorker(): Match? {
        if (floor.idleWorkerIds().isNotEmpty()) return null
        val specs = unstaffedMachines().mapNotNull(::specOf)
        return Match(cards = workerCards { worker -> specs.any { it.canBeOperatedBy(worker, world.workersById) } })
    }

    /** The first idle worker that can take one of [machines] now, and that machine. */
    private fun idleWorkerFor(machines: List<PlacedShopObject.Machine>): Match? {
        if (machines.isEmpty()) return null
        return floor.idleWorkerIds().firstNotNullOfOrNull { workerId ->
            val targets = floor.assignmentTargetsFor(workerId, world.workersById)
            machines.firstOrNull { AssignmentTarget.Machine(it.id) in targets }
                ?.let { Match(workerId = workerId, unitId = it.id) }
        }
    }

    private fun faultyWithoutQa(): Match? {
        val isFaultyOnBelt = floor.activeProducts.any { it.isFaulty && it.state == ShopProductState.ON_BELT }
        val hasQa = machines().any { specOf(it)?.type == MachineType.QA } ||
            workers().any { it.qaPostTile != null }
        if (!isFaultyOnBelt || hasQa) return null
        return Match(
            tiles = floor.beltSideTiles.filter { floor.grid.isBuildable(it) && !floor.isOccupied(it) },
            cards = machineCards { it.type == MachineType.QA }
        )
    }

    private fun sabotageWithoutGuard(): Match? {
        val isSabotaged = isSabotageSeen ||
            floor.activeProducts.any { it.faultReason == ProductFaultReason.SABOTAGE }
        if (!isSabotaged || workers().any { isGuard(world.workersById[it.catalogId]) }) return null
        return Match(cards = workerCards(::isGuard))
    }

    private fun upgradeAffordable(): Match? =
        floor.placedObjects
            .firstOrNull { unit ->
                floor.upgradeOptionsFor(unit.id, world.workersById, world.evaluationContext)
                    .any { it.cost <= floor.cash }
            }
            ?.let { Match(unitId = it.id) }

    private fun machineLacksInput(): Match? =
        machines()
            .filterNot { it.isBroken }
            .firstOrNull { machine ->
                val buffer = floor.machineRecipeStateFor(machine.id)?.inputBuffer.orEmpty()
                floor.machineProductionStateFor(machine.id) == null &&
                    specOf(machine)?.recipe?.inputs.orEmpty().any { (buffer[it.productId] ?: 0) < it.quantity }
            }
            ?.let { Match(unitId = it.id) }

    /** The box card while a cat stops the work, and the free tiles around the cat once the card is selected. */
    private fun catWithoutBox(): Match? {
        val cats = floor.sittingCatIds.mapNotNull(floor::findObjectById)
        if (cats.isEmpty() || machines().any { specOf(it).isBox() }) return null
        val card = ui.selectedCard?.takeIf { it.isAffordableBox() }
            ?: return Match(cards = machineCards { it.isBox() })
        val tiles = cats.flatMap { cat -> tilesAround(cat.position) }.distinct().filter { tile ->
            floor.placementCandidates(card.kind, card.catalogId, tile, PROBE_ID, world.workersById)
                .any(floor::canPlaceObject)
        }
        return Match(tiles = tiles)
    }

    /** Somebody was taken away: points at a worker who can still hide in a costume. */
    private fun workerTaken(): Match? {
        if (!floor.isAnyoneAbsent) return null
        return workers()
            .firstOrNull { worker ->
                floor.costumeOptionsFor(worker.id, world.evaluationContext).any { it.price <= floor.cash }
            }
            ?.let { Match(workerId = it.id) }
    }

    /** Points at the first broken machine that there is cash to repair. */
    private fun machineBroken(): Match? =
        machines()
            .firstOrNull { machine -> floor.repairQuote(machine.id)?.let { it <= floor.cash } == true }
            ?.let { Match(unitId = it.id) }

    private fun tilesAround(center: TileCoordinate): List<TileCoordinate> =
        (-BOX_REACH..BOX_REACH).flatMap { x ->
            (-BOX_REACH..BOX_REACH).map { y -> TileCoordinate(center.x + x, center.y + y) }
        }

    private fun MachineSpec?.isBox(): Boolean = this?.fixtureProfile is FixtureProfile.CardboardBox

    private fun PurchaseOffer.isAffordableBox(): Boolean =
        kind == PlacedShopObjectKind.MACHINE && world.machinesById[catalogId].isBox() && isAffordable(this)

    private fun machines(): List<PlacedShopObject.Machine> =
        floor.placedObjects.filterIsInstance<PlacedShopObject.Machine>()

    private fun workers(): List<PlacedShopObject.Worker> =
        floor.placedObjects.filterIsInstance<PlacedShopObject.Worker>()

    private fun unstaffedMachines(): List<PlacedShopObject.Machine> {
        val staffed = workers().mapNotNullTo(HashSet()) { it.assignedMachineId } + floor.waitingMachineIds
        return machines().filter { !it.isBroken && it.id !in staffed && specOf(it)?.requiresOperator() == true }
    }

    private fun specOf(machine: PlacedShopObject.Machine): MachineSpec? = world.machinesById[machine.catalogId]

    private fun isGuard(worker: WorkerProfile?): Boolean = worker?.profileFor(WorkerRole.SECURITY) != null

    private fun isAffordable(offer: PurchaseOffer): Boolean =
        bankCardPrice(BankEntry(offer), floor, world.workersById).affordable

    private fun machineCards(wanted: (MachineSpec) -> Boolean): List<PurchaseOffer> =
        world.offers.filter { offer ->
            offer.kind == PlacedShopObjectKind.MACHINE &&
                world.machinesById[offer.catalogId]?.let(wanted) == true &&
                isAffordable(offer)
        }

    private fun workerCards(wanted: (WorkerProfile) -> Boolean): List<PurchaseOffer> =
        world.offers.filter { offer ->
            offer.kind == PlacedShopObjectKind.WORKER &&
                world.workersById[offer.catalogId]?.let(wanted) == true &&
                isAffordable(offer)
        }

    private companion object {
        const val PROBE_ID = "hint-probe"

        /** How far from a cat the marked tiles go, which is well inside the reach of a box. */
        const val BOX_REACH = 2
    }
}
