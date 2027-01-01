package com.faultory.core.shop.systems

import com.faultory.core.content.FixtureProfile
import com.faultory.core.shop.BarrelWriteUps
import com.faultory.core.shop.InspectionState
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopProductState
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.UnitPhase
import com.faultory.core.shop.Violation
import com.faultory.core.shop.ViolationKind

/**
 * What an inspector can write up now: puddles, products on the floor, fallen workers of the player and
 * leaky barrels. Each inspector writes a violation up once, but a barrel several times.
 *
 * Wet tiles that touch by their sides are one puddle. One that touches a written-up tile belongs to the
 * same puddle, so it is written up as well.
 */
internal class Violations(
    private val access: InspectorAccess,
    private val wetFloor: WetFloorReads,
    private val steps: VisitorSteps
) {
    /** [inspection] after [deltaSeconds]: without what is over, so that it counts again when it comes back. */
    fun refresh(inspection: InspectionState, deltaSeconds: Float): InspectionState = inspection.copy(
        writtenWorkerIds = inspection.writtenWorkerIds.filter(::isFallen),
        writtenTiles = puddlesAt(inspection.writtenTiles).flatten(),
        writtenBarrels = inspection.writtenBarrels.map {
            it.copy(cooldownSeconds = (it.cooldownSeconds - deltaSeconds).coerceAtLeast(0f))
        }
    )

    fun openFor(inspection: InspectionState): List<Violation> {
        val candidates = puddles() +
            access.activeProducts.map { Violation(ViolationKind.PRODUCT, objectId = it.id) } +
            access.placedWorkers.map { Violation(ViolationKind.FALLEN_WORKER, objectId = it.id) } +
            access.fixtures<FixtureProfile.LeakyBarrel>()
                .map { (barrel, _) -> Violation(ViolationKind.LEAKY_BARREL, objectId = barrel.id) }
        return candidates.filter { isOpen(it, inspection) }
    }

    /** Whether [violation] is still there and still to be written up. */
    fun isOpen(violation: Violation, inspection: InspectionState): Boolean {
        val objectId = violation.objectId
        return when (violation.kind) {
            ViolationKind.PUDDLE -> violation.tile != null && wetFloor.isWet(violation.tile) &&
                violation.tile !in inspection.writtenTiles
            ViolationKind.PRODUCT -> objectId !in inspection.writtenProductIds &&
                access.productById(objectId)?.state == ShopProductState.ON_FLOOR
            ViolationKind.FALLEN_WORKER ->
                objectId != null && objectId !in inspection.writtenWorkerIds && isFallen(objectId)
            ViolationKind.LEAKY_BARREL -> objectId != null && isBarrelOpen(objectId, inspection)
        }
    }

    /** Where [inspector] can write [violation] up: beside it, or in the puddle. */
    fun placesFor(violation: Violation, inspector: PlacedShopObject.Worker): Set<TileCoordinate> {
        if (violation.kind == ViolationKind.PUDDLE) {
            val puddle = violation.tile?.let(wetFloor::puddleAt).orEmpty()
            return steps.standingTiles(puddle, inspector) + steps.tilesBeside(puddle, inspector)
        }
        return steps.tilesBeside(tilesOf(violation), inspector)
    }

    fun tilesOf(violation: Violation): Set<TileCoordinate> = when (violation.kind) {
        ViolationKind.PUDDLE -> violation.tile?.let(wetFloor::puddleAt).orEmpty()
        ViolationKind.PRODUCT -> setOfNotNull(access.productById(violation.objectId)?.tile)
        ViolationKind.FALLEN_WORKER,
        ViolationKind.LEAKY_BARREL ->
            violation.objectId?.let(access::findObjectById)?.let(access::occupiedTilesFor).orEmpty()
    }

    /** [inspection] with [violation] on its list. */
    fun writeUp(violation: Violation, inspection: InspectionState): InspectionState {
        val objectId = violation.objectId
        return when (violation.kind) {
            ViolationKind.PUDDLE -> inspection.copy(writtenTiles = inspection.writtenTiles + tilesOf(violation))
            ViolationKind.PRODUCT ->
                inspection.copy(writtenProductIds = inspection.writtenProductIds + listOfNotNull(objectId))
            ViolationKind.FALLEN_WORKER ->
                inspection.copy(writtenWorkerIds = inspection.writtenWorkerIds + listOfNotNull(objectId))
            ViolationKind.LEAKY_BARREL -> {
                val (barrel, profile) = barrelOf(objectId) ?: return inspection
                val count = inspection.writtenBarrels.firstOrNull { it.machineId == barrel.id }?.count ?: 0
                inspection.copy(
                    writtenBarrels = inspection.writtenBarrels.filterNot { it.machineId == barrel.id } +
                        BarrelWriteUps(barrel.id, count + 1, profile.repeatSeconds)
                )
            }
        }
    }

    private fun puddles(): List<Violation> =
        puddlesAt(wetFloor.wetTiles.keys).map { Violation(ViolationKind.PUDDLE, tile = it.first()) }

    /** Every puddle that covers one of [tiles], once. */
    private fun puddlesAt(tiles: Collection<TileCoordinate>): List<Set<TileCoordinate>> {
        val seen = HashSet<TileCoordinate>()
        return tiles.mapNotNull { tile ->
            if (tile in seen) null else wetFloor.puddleAt(tile).takeIf { it.isNotEmpty() }?.also(seen::addAll)
        }
    }

    private fun isBarrelOpen(barrelId: String, inspection: InspectionState): Boolean {
        val (_, profile) = barrelOf(barrelId) ?: return false
        val writeUps = inspection.writtenBarrels.firstOrNull { it.machineId == barrelId } ?: return true
        return writeUps.count < profile.writeUpsPerVisit && writeUps.cooldownSeconds <= 0f
    }

    private fun barrelOf(barrelId: String?) =
        access.fixtures<FixtureProfile.LeakyBarrel>().firstOrNull { (barrel, _) -> barrel.id == barrelId }

    private fun isFallen(workerId: String): Boolean {
        val worker = access.findObjectById(workerId) as? PlacedShopObject.Worker ?: return false
        return !worker.isSpawned && access.animationStateFor(workerId).unitPhase in FALLEN_PHASES
    }

    private companion object {
        val FALLEN_PHASES = setOf(UnitPhase.FALLING, UnitPhase.LYING, UnitPhase.STANDING)
    }
}
