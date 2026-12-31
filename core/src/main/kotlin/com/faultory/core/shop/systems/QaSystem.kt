package com.faultory.core.shop.systems

import com.faultory.core.content.FaultyProductStrategy
import com.faultory.core.content.MachineSlotType
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.qaAccepts
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.FaultyProductStoredEvent
import com.faultory.core.encounters.ProductDestroyedEvent
import com.faultory.core.encounters.ProductHandedOverEvent
import com.faultory.core.encounters.ProductPlacedOnBeltEvent
import com.faultory.core.encounters.ProductPlacedOnFloorEvent
import com.faultory.core.encounters.QaInspectionCompletedEvent
import com.faultory.core.encounters.QaInspectionStartedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.QaInspectionState
import com.faultory.core.shop.ShopProduct
import com.faultory.core.shop.ShopProductState
import com.faultory.core.shop.UnitPhase
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.manhattanDistanceTo
import kotlin.random.Random

private data class QaInspectorConfig(
    val inspectionDurationSeconds: Float,
    val detectionAccuracy: Float,
    val falsePositiveChance: Float,
    val faultyProductStrategy: FaultyProductStrategy,
    val acceptedProductIds: Set<String>
) {
    fun accepts(productId: String): Boolean = qaAccepts(acceptedProductIds, productId)
}

internal class QaSystem(
    private val access: QaAccess,
    private val qaPostLocator: QaPostLocator,
    private val random: Random,
    private val events: ShopFloorEvents = ShopFloorEvents(),
    private val chance: ChanceOracle = RandomChanceOracle(random),
    private val conditions: WorkerConditions = WorkerConditions.NONE,
    private val machineConditions: MachineConditions = MachineConditions.NONE
) : SimulationSystem {
    private val placedMachines get() = access.placedMachines
    private val placedWorkers get() = access.placedWorkers
    private val mutableQaInspectionStates get() = access.mutableQaInspectionStates
    private val machineSpecsById get() = access.machineSpecsById
    private val grid get() = access.grid

    override val phase = SimulationPhase.QUALITY

    override fun step(context: SystemContext) = update(context.deltaSeconds, context.workerProfilesById)

    fun update(deltaSeconds: Float, workerProfilesById: Map<String, WorkerProfile>) {
        startQaInspections(workerProfilesById)

        // One pass over the inspections: advance each, then resolve any that are complete now —
        // including ones whose disposition (no free tile, no producer to hand to) could not run on
        // an earlier frame. Iterating a snapshot of the inspector ids keeps the loop stable while a
        // resolve removes its entry; `indexOfId` / `byId` are O(1) so the pass is linear, not
        // quadratic.
        for (inspectorId in mutableQaInspectionStates.map { it.inspectorObjectId }) {
            val index = mutableQaInspectionStates.indexOfId(inspectorId)
            if (index < 0) continue
            if (!mutableQaInspectionStates[index].isComplete) {
                advanceInspection(index, deltaSeconds, workerProfilesById)
            }
            val completed = mutableQaInspectionStates.byId(inspectorId)?.takeIf { it.isComplete } ?: continue
            resolveCompletedQaInspection(completed, workerProfilesById)
        }
    }

    private fun advanceInspection(
        inspectionIndex: Int,
        deltaSeconds: Float,
        workerProfilesById: Map<String, WorkerProfile>
    ) {
        val currentState = mutableQaInspectionStates[inspectionIndex]
        if (machineConditions.isHalted(currentState.inspectorObjectId)) return
        val inspector = access.findObjectById(currentState.inspectorObjectId) ?: return
        val config = qaConfigFor(inspector, workerProfilesById, requireReady = true) ?: return
        val product = access.productById(currentState.productId) ?: run {
            mutableQaInspectionStates.removeAt(inspectionIndex)
            access.clearWorkerHold(inspector.id)
            return
        }

        val condition = conditionOf(inspector)
        val updatedProgress = (currentState.progressSeconds + deltaSeconds * condition.speedFactor)
            .coerceAtMost(config.inspectionDurationSeconds)
        val isComplete = updatedProgress >= config.inspectionDurationSeconds
        val verdict = if (isComplete) classifyProduct(product, config, condition) else null
        mutableQaInspectionStates[inspectionIndex] = currentState.copy(
            progressSeconds = updatedProgress,
            isComplete = isComplete,
            classifiedAsFaulty = verdict
        )
        // Published on the transition, not in the resolve step: a disposition that cannot run
        // yet (no free tile, no producer to hand to) is retried every frame, and the verdict
        // was still only reached once.
        if (verdict != null) {
            events.publish {
                QaInspectionCompletedEvent(
                    objectId = inspector.id,
                    productInstanceId = product.id,
                    productId = product.productId,
                    classifiedAsFaulty = verdict,
                    actuallyFaulty = product.isFaulty,
                    levelId = it
                )
            }
        }
    }

    private fun startQaInspections(workerProfilesById: Map<String, WorkerProfile>) {
        startMachineQaInspections(workerProfilesById)
        startWorkerQaInspections(workerProfilesById)
    }

    private fun startMachineQaInspections(workerProfilesById: Map<String, WorkerProfile>) {
        for (machine in placedMachines) {
            if (mutableQaInspectionStates.byId(machine.id) != null) continue
            if (machineConditions.isHalted(machine.id)) continue

            val machineSpec = machineSpecsById[machine.catalogId] ?: continue
            if (machineSpec.type != MachineType.QA) continue

            val config = qaConfigFor(machine, workerProfilesById, requireReady = true) ?: continue
            val beltTile = qaInspectionTileForMachine(machine) ?: continue
            val product = access.productAtBeltTile(beltTile) ?: continue
            if (!config.accepts(product.productId)) continue
            if (machine.id in product.inspectedByObjectIds) continue

            holdProductForInspection(product.id, machine.id)
            mutableQaInspectionStates += QaInspectionState(
                inspectorObjectId = machine.id,
                productId = product.id,
                beltTile = beltTile
            )
            publishInspectionStarted(machine.id, product)
        }
    }

    private fun startWorkerQaInspections(workerProfilesById: Map<String, WorkerProfile>) {
        for (worker in placedWorkers) {
            if (mutableQaInspectionStates.byId(worker.id) != null) continue
            if (worker.carriedProductId != null ||
                worker.qaPostTile == null ||
                !access.isWorkerAtQaPost(worker)
            ) {
                continue
            }

            val config = qaConfigFor(worker, workerProfilesById, requireReady = true) ?: continue
            val beltTile = qaPostLocator.beltTileInspectedBy(worker) ?: continue
            val product = access.productAtBeltTile(beltTile) ?: continue
            if (!config.accepts(product.productId)) continue
            if (worker.id in product.inspectedByObjectIds) continue

            holdProductForInspection(product.id, worker.id)
            mutableQaInspectionStates += QaInspectionState(
                inspectorObjectId = worker.id,
                productId = product.id,
                beltTile = beltTile
            )
            publishInspectionStarted(worker.id, product)
        }
    }

    private fun publishInspectionStarted(inspectorId: String, product: ShopProduct) {
        events.publish {
            QaInspectionStartedEvent(
                objectId = inspectorId,
                productInstanceId = product.id,
                productId = product.productId,
                levelId = it
            )
        }
    }

    private fun resolveCompletedQaInspection(
        inspection: QaInspectionState,
        workerProfilesById: Map<String, WorkerProfile>
    ) {
        val inspectionIndex = mutableQaInspectionStates.indexOfId(inspection.inspectorObjectId)
        if (inspectionIndex < 0) return

        val inspector = access.findObjectById(inspection.inspectorObjectId) ?: run {
            mutableQaInspectionStates.removeAt(inspectionIndex)
            return
        }
        val config = qaConfigFor(inspector, workerProfilesById, requireReady = false) ?: run {
            mutableQaInspectionStates.removeAt(inspectionIndex)
            return
        }
        val product = access.productById(inspection.productId) ?: run {
            access.clearWorkerHold(inspector.id)
            mutableQaInspectionStates.removeAt(inspectionIndex)
            return
        }

        markProductInspectedBy(product.id, inspector.id)

        val handled = when (inspection.classifiedAsFaulty) {
            true -> when (config.faultyProductStrategy) {
                FaultyProductStrategy.DESTROY -> destroyHeldProduct(product.id, inspector.id)
                FaultyProductStrategy.PUT_ON_FREE_TILE -> placeFaultyProductOnFreeTile(product.id, inspector, inspection.beltTile)
                FaultyProductStrategy.HAND_TO_PRODUCER -> handFaultyProductToProducer(product.id, inspector, inspection.beltTile)
            }
            false -> returnInspectedProductToBelt(product.id, inspector.id, inspection.beltTile)
            null -> false
        }

        if (handled) {
            mutableQaInspectionStates.removeAt(inspectionIndex)
        }
    }

    private fun holdProductForInspection(productId: String, holderObjectId: String) {
        val holderWorker = access.findObjectById(holderObjectId) as? PlacedShopObject.Worker
        access.updateProduct(productId) { product ->
            product.state = ShopProductState.CARRIED
            product.tile = null
            product.carrierWorkerId = if (holderWorker != null) holderObjectId else null
            product.holderObjectId = holderObjectId
        } ?: return
        if (holderWorker != null) {
            access.updateWorker(holderWorker.id) {
                it.carriedProductId = productId
                it.movementPath = emptyList()
                it.movementProgress = 0f
            }
        }
    }

    private fun returnInspectedProductToBelt(
        productId: String,
        inspectorId: String,
        beltTile: TileCoordinate
    ): Boolean {
        if (access.isOccupied(beltTile, ignoreProductId = productId)) return false

        val returned = access.updateProduct(productId) {
            it.state = ShopProductState.ON_BELT
            it.tile = beltTile
            it.carrierWorkerId = null
            it.holderObjectId = null
            it.reworkTargetMachineId = null
        } ?: return false
        access.clearWorkerHold(inspectorId)
        events.publish {
            ProductPlacedOnBeltEvent(
                productInstanceId = returned.id,
                productId = returned.productId,
                tile = beltTile,
                byObjectId = inspectorId,
                levelId = it
            )
        }
        return true
    }

    private fun destroyHeldProduct(productId: String, inspectorId: String): Boolean {
        if (access.productById(productId) == null) return false

        val inspector = access.findObjectById(inspectorId) as? PlacedShopObject.Worker
        if (inspector == null) {
            // Machine inspector — destroy instantly.
            val destroyed = access.removeProduct(productId) ?: return false
            events.publish {
                ProductDestroyedEvent(
                    objectId = inspectorId,
                    productInstanceId = destroyed.id,
                    productId = destroyed.productId,
                    faultReason = destroyed.faultReason,
                    levelId = it
                )
            }
            return true
        }

        if (access.animationStateFor(inspector.id).unitPhase == UnitPhase.DESTROYING_PRODUCT) {
            // Phase already running for this product — nothing to start.
            return false
        }
        UnitPhaseSystem.startDestroyProduct(inspector.id, access, access, access.floorTuning.destroyProductSeconds)
        return true
    }

    private fun placeFaultyProductOnFreeTile(
        productId: String,
        inspector: PlacedShopObject,
        beltTile: TileCoordinate
    ): Boolean {
        if (access.productById(productId) == null) return false

        val targetTile = grid.orthogonalNeighbors(beltTile)
            .filter { candidate ->
                candidate !in grid.beltTiles &&
                    candidate !in grid.doorTiles &&
                    !access.isOccupied(candidate, ignoreProductId = productId, ignoreObjectId = inspector.id)
            }
            .minWithOrNull(
                compareBy<TileCoordinate> { it.manhattanDistanceTo(inspector.position) }
                    .thenBy { it.x }
                    .thenBy { it.y }
            ) ?: return false

        val discarded = access.updateProduct(productId) {
            it.state = ShopProductState.ON_FLOOR
            it.tile = targetTile
            it.carrierWorkerId = null
            it.holderObjectId = null
            it.reworkTargetMachineId = null
        } ?: return false
        access.clearWorkerHold(inspector.id)
        events.publish {
            ProductPlacedOnFloorEvent(
                productInstanceId = discarded.id,
                productId = discarded.productId,
                tile = targetTile,
                byObjectId = inspector.id,
                levelId = it
            )
        }
        return true
    }

    private fun handFaultyProductToProducer(
        productId: String,
        inspector: PlacedShopObject,
        originTile: TileCoordinate
    ): Boolean {
        if (access.productById(productId) == null) return false

        val targetWorker = nearestAvailableProducerWorker(originTile)
        if (targetWorker != null) {
            val handed = access.updateProduct(productId) {
                it.state = ShopProductState.CARRIED
                it.tile = null
                it.carrierWorkerId = targetWorker.id
                it.holderObjectId = targetWorker.id
                it.reworkTargetMachineId = targetWorker.assignedMachineId
            }
            val received = access.updateWorker(targetWorker.id) {
                it.carriedProductId = productId
                it.movementPath = emptyList()
                it.movementProgress = 0f
            }
            if (handed != null && received != null) {
                access.clearWorkerHold(inspector.id)
                events.publish {
                    ProductHandedOverEvent(
                        objectId = inspector.id,
                        giverRole = (inspector as? PlacedShopObject.Worker)?.workerRole,
                        recipientObjectId = targetWorker.id,
                        recipientRole = targetWorker.workerRole,
                        productInstanceId = handed.id,
                        productId = handed.productId,
                        levelId = it
                    )
                }
                return true
            }
        }

        val automaticProducer = nearestAutomaticProducerWithCapacity(originTile)
        if (automaticProducer != null) {
            val stocked = access.updateMachine(automaticProducer.id) {
                it.faultyInventoryCount += 1
            }
            if (stocked != null) {
                val stored = access.removeProduct(productId) ?: return false
                access.clearWorkerHold(inspector.id)
                events.publish {
                    FaultyProductStoredEvent(
                        machineId = automaticProducer.id,
                        productInstanceId = stored.id,
                        productId = stored.productId,
                        levelId = it
                    )
                }
                return true
            }
        }

        return false
    }

    private fun nearestAvailableProducerWorker(originTile: TileCoordinate): PlacedShopObject.Worker? {
        return placedWorkers
            .asSequence()
            .filter { it.workerRole == WorkerRole.PRODUCER_OPERATOR }
            .filter { it.assignedMachineId != null && it.assignedSlotIndex != null }
            .filter { it.carriedProductId == null && it.movementPath.isEmpty() }
            .filter(access::isWorkerAtAssignedSlot)
            .filter { worker ->
                val machine = worker.assignedMachineId?.let { access.findObjectById(it) } ?: return@filter false
                val machineSpec = machineSpecsById[machine.catalogId] ?: return@filter false
                machineSpec.type == MachineType.PRODUCER
            }
            .minWithOrNull(compareBy<PlacedShopObject> { it.position.manhattanDistanceTo(originTile) }.thenBy { it.id })
    }

    private fun nearestAutomaticProducerWithCapacity(originTile: TileCoordinate): PlacedShopObject.Machine? {
        return placedMachines
            .asSequence()
            .filter { machine ->
                val machineSpec = machineSpecsById[machine.catalogId] ?: return@filter false
                val recipe = machineSpec.recipe ?: return@filter false
                machineSpec.type == MachineType.PRODUCER &&
                    machineSpec.manuality == Manuality.AUTOMATIC &&
                    recipe.faultyProductCapacity > 0 &&
                    machine.faultyInventoryCount < recipe.faultyProductCapacity &&
                    !machineConditions.isHalted(machine.id)
            }
            .minWithOrNull(compareBy<PlacedShopObject> { it.position.manhattanDistanceTo(originTile) }.thenBy { it.id })
    }

    private fun qaConfigFor(
        inspector: PlacedShopObject,
        workerProfilesById: Map<String, WorkerProfile>,
        requireReady: Boolean
    ): QaInspectorConfig? {
        return when (inspector) {
            is PlacedShopObject.Machine -> {
                val machineSpec = machineSpecsById[inspector.catalogId] ?: return null
                if (machineSpec.type != MachineType.QA) return null

                if (requireReady && machineSpec.manuality == Manuality.HUMAN_OPERATED) {
                    val operator = access.operatorWorkerForMachine(inspector.id) ?: return null
                    if (!access.isWorkerAtAssignedSlot(operator) || operator.carriedProductId != null || operator.movementPath.isNotEmpty()) {
                        return null
                    }
                    val workerProfile = workerProfilesById[operator.catalogId] ?: return null
                    if (!machineSpec.canAcceptOperator(workerProfile, workerProfilesById)) return null
                }

                val qaProfile = machineSpec.qaProfile ?: return null
                QaInspectorConfig(
                    inspectionDurationSeconds = qaProfile.inspectionDurationSeconds,
                    detectionAccuracy = qaProfile.detectionAccuracy,
                    falsePositiveChance = qaProfile.falsePositiveChance,
                    faultyProductStrategy = qaProfile.faultyProductStrategy,
                    acceptedProductIds = machineSpec.productIds.toSet()
                )
            }

            is PlacedShopObject.Worker -> {
                val workerProfile = workerProfilesById[inspector.catalogId] ?: return null
                val qaRoleProfile = workerProfile.profileFor(WorkerRole.QA) ?: return null
                if (requireReady) {
                    if (inspector.qaPostTile == null || !access.isWorkerAtQaPost(inspector) || inspector.movementPath.isNotEmpty()) {
                        return null
                    }
                }
                val inspectionDuration = qaRoleProfile.inspectionDurationSeconds ?: return null
                val detectionAccuracy = qaRoleProfile.detectionAccuracy ?: return null
                val strategy = qaRoleProfile.faultyProductStrategy ?: return null
                QaInspectorConfig(
                    inspectionDurationSeconds = inspectionDuration,
                    detectionAccuracy = detectionAccuracy,
                    falsePositiveChance = qaRoleProfile.falsePositiveChance,
                    faultyProductStrategy = strategy,
                    acceptedProductIds = qaRoleProfile.acceptedProductIds.toSet()
                )
            }
        }
    }

    private fun qaInspectionTileForMachine(machine: PlacedShopObject.Machine): TileCoordinate? {
        return access.slotPositionsFor(machine, MachineSlotType.QA).firstOrNull()?.accessTile
    }

    /** The condition of [inspector], or of whoever operates it. */
    private fun conditionOf(inspector: PlacedShopObject): WorkerCondition {
        val inspecting = when (inspector) {
            is PlacedShopObject.Worker -> inspector
            is PlacedShopObject.Machine -> access.operatorWorkerForMachine(inspector.id)
        }
        return inspecting?.let { conditions.conditionOf(it.id) } ?: WorkerCondition.NONE
    }

    private fun classifyProduct(
        product: ShopProduct,
        config: QaInspectorConfig,
        condition: WorkerCondition
    ): Boolean {
        return if (product.isFaulty) {
            chance.roll(ChanceKind.QA_DETECTION, config.detectionAccuracy * condition.detectionFactor)
        } else {
            chance.roll(ChanceKind.QA_FALSE_POSITIVE, config.falsePositiveChance)
        }
    }

    private fun markProductInspectedBy(productId: String, inspectorId: String) {
        val product = access.productById(productId) ?: return
        if (inspectorId in product.inspectedByObjectIds) return
        access.updateProduct(productId) {
            it.inspectedByObjectIds = it.inspectedByObjectIds + inspectorId
        }
    }
}
