package com.faultory.core.shop.systems

import com.faultory.core.content.MachineRecipe
import com.faultory.core.content.MachineSlotType
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.MachineInputLoadedEvent
import com.faultory.core.encounters.MachineInputSource
import com.faultory.core.encounters.ProductHandedOverEvent
import com.faultory.core.encounters.ProductPlacedOnBeltEvent
import com.faultory.core.encounters.ProductPlacedOnFloorEvent
import com.faultory.core.encounters.ProductionCompletedEvent
import com.faultory.core.encounters.ProductionStartedEvent
import com.faultory.core.encounters.SabotageCommittedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.shop.MachineProductionState
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.shop.QueuedMachineOutput
import com.faultory.core.shop.ShopProduct
import com.faultory.core.shop.ShopProductState
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.manhattanDistanceTo
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random

internal class ProductionSystem(
    private val access: ProductionAccess,
    private val recipeBuffers: MachineRecipeBuffers,
    private val random: Random,
    private val events: ShopFloorEvents = ShopFloorEvents(),
    private val chance: ChanceOracle = RandomChanceOracle(random),
    private val conditions: WorkerConditions = WorkerConditions.NONE,
    private val machineConditions: MachineConditions = MachineConditions.NONE
) : SimulationSystem {
    private val grid get() = access.grid
    private val placedMachines get() = access.placedMachines
    private val mutableMachineProductionStates get() = access.mutableMachineProductionStates
    private val mutableMachineRecipeStates get() = access.mutableMachineRecipeStates
    private val machineSpecsById get() = access.machineSpecsById

    /** The belts never move, and every automatic machine with output waiting asks each tick. */
    private val beltDistanceByTile = HashMap<TileCoordinate, Int>()

    /**
     * The recipe tick. Belt intake ([ProductionBeltIntakeSystem]) runs before it and output drain
     * ([ProductionOutputSystem]) after it, both in [SimulationPhase.PRODUCTION]; recipe-state
     * cleanup ([RecipeStateCleanupSystem]) runs in [SimulationPhase.CLEANUP].
     */
    override val phase = SimulationPhase.PRODUCTION

    override fun step(context: SystemContext) = update(context.deltaSeconds, context.workerProfilesById)

    fun update(
        deltaSeconds: Float,
        workerProfilesById: Map<String, WorkerProfile>
    ) {
        for (machine in placedMachines) {
            val machineSpec = machineSpecsById[machine.catalogId] ?: continue
            if (machineSpec.type != MachineType.PRODUCER) continue
            val recipe = machineSpec.recipe ?: continue
            tickRecipeMachine(machine, machineSpec, recipe, deltaSeconds, workerProfilesById)
        }
    }

    private fun tickRecipeMachine(
        machine: PlacedShopObject.Machine,
        machineSpec: MachineSpec,
        recipe: MachineRecipe,
        deltaSeconds: Float,
        workerProfilesById: Map<String, WorkerProfile>
    ) {
        val recipeState = recipeBuffers.ensureFor(machine.id)
        val productionIndex = mutableMachineProductionStates.indexOfId(machine.id)
        val isHalted = machineConditions.isHalted(machine.id)

        if (productionIndex < 0) {
            if (isHalted) return
            if (recipeState.outputQueue.size >= access.floorTuning.machineOutputQueueCap) {
                return
            }
            if (!recipeBuffers.hasInputsFor(machine.id, recipe)) {
                return
            }
            if (!canStartRecipeProduction(machine, machineSpec, workerProfilesById)) {
                return
            }
            val inputFault = recipeBuffers.consumeInputs(machine.id, recipe)
            val rolledFault = rollFaultReason(machine, machineSpec, recipe, workerProfilesById)
            val startedState = MachineProductionState(
                machineId = machine.id,
                productInstanceId = access.createProductId(),
                productId = recipe.outputProductId,
                faultReason = MachineRecipeBuffers.worstFault(inputFault, rolledFault),
                progressSeconds = 0f,
                isComplete = false
            )
            mutableMachineProductionStates += startedState
            access.recordProductionStart()
            events.publish {
                ProductionStartedEvent(
                    machineId = machine.id,
                    productInstanceId = startedState.productInstanceId,
                    productId = startedState.productId,
                    faultReason = startedState.faultReason,
                    levelId = it
                )
            }
            // Only a fault rolled here is an act of sabotage; one inherited from a spoiled input
            // was already reported when it happened upstream.
            if (rolledFault == ProductFaultReason.SABOTAGE) {
                val saboteurId = access.operatorWorkerForMachine(machine.id)?.id
                if (saboteurId != null) {
                    events.publish {
                        SabotageCommittedEvent(
                            machineId = machine.id,
                            objectId = saboteurId,
                            productInstanceId = startedState.productInstanceId,
                            productId = startedState.productId,
                            levelId = it
                        )
                    }
                }
            }
            return
        }

        val productionState = mutableMachineProductionStates[productionIndex]
        if (productionState.isComplete) {
            val queued = QueuedMachineOutput(
                productInstanceId = productionState.productInstanceId,
                productId = productionState.productId,
                faultReason = productionState.faultReason
            )
            recipeBuffers.queueOutput(machine.id, queued)
            mutableMachineProductionStates.removeAt(productionIndex)
            return
        }
        if (isHalted) return

        val updatedProgress = (productionState.progressSeconds + deltaSeconds * speedFactorOf(machine, machineSpec))
            .coerceAtMost(recipe.durationSeconds)
        val isComplete = updatedProgress >= recipe.durationSeconds
        if (isComplete) {
            val completedState = productionState.copy(
                progressSeconds = updatedProgress,
                isComplete = true
            )
            val queued = QueuedMachineOutput(
                productInstanceId = completedState.productInstanceId,
                productId = completedState.productId,
                faultReason = completedState.faultReason
            )
            recipeBuffers.queueOutput(machine.id, queued)
            mutableMachineProductionStates.removeAt(productionIndex)
            events.publish {
                ProductionCompletedEvent(
                    machineId = machine.id,
                    productInstanceId = completedState.productInstanceId,
                    productId = completedState.productId,
                    faultReason = completedState.faultReason,
                    levelId = it
                )
            }
            return
        }

        mutableMachineProductionStates[productionIndex] = productionState.copy(
            progressSeconds = updatedProgress,
            isComplete = false
        )
    }

    private fun speedFactorOf(machine: PlacedShopObject.Machine, machineSpec: MachineSpec): Float =
        if (machineSpec.manuality == Manuality.AUTOMATIC) 1f
        else access.operatorWorkerForMachine(machine.id)?.let { conditions.conditionOf(it.id).speedFactor } ?: 1f

    private fun canStartRecipeProduction(
        machine: PlacedShopObject.Machine,
        machineSpec: MachineSpec,
        workerProfilesById: Map<String, WorkerProfile>
    ): Boolean {
        val recipe = machineSpec.recipe ?: return false
        if (recipe.faultyProductCapacity > 0 && machine.faultyInventoryCount >= recipe.faultyProductCapacity) {
            return false
        }
        if (machineSpec.manuality == Manuality.AUTOMATIC) {
            return true
        }
        val operator = access.operatorWorkerForMachine(machine.id) ?: return false
        if (!access.isWorkerAtAssignedSlot(operator)) return false
        if (operator.carriedProductId != null || operator.movementPath.isNotEmpty()) return false
        val workerProfile = workerProfilesById[operator.catalogId] ?: return false
        return machineSpec.canAcceptOperator(workerProfile, workerProfilesById)
    }

    fun acceptBeltInputs() {
        for (machine in placedMachines) {
            val machineSpec = machineSpecsById[machine.catalogId] ?: continue
            if (machineSpec.type != MachineType.PRODUCER) continue
            val recipe = machineSpec.recipe ?: continue
            val inputSlots = access.slotPositionsFor(machine, MachineSlotType.BELT_INPUT)
            if (inputSlots.isEmpty() || machineConditions.isHalted(machine.id)) continue

            for (slot in inputSlots) {
                val accessTile = slot.accessTile
                if (accessTile !in grid.beltTiles) continue
                if (grid.nextBeltTile(accessTile) != null) continue
                val product = access.productAtBeltTile(accessTile) ?: continue
                if (product.holderObjectId != null) continue
                if (recipe.inputs.none { it.productId == product.productId }) continue
                val intake = product.takeIf { hasRoomFor(machine, recipe, it) }
                    ?: queuedBehind(accessTile).firstOrNull { hasRoomFor(machine, recipe, it) }
                    ?: continue
                loadFromBelt(machine, intake)
            }
        }
    }

    private fun hasRoomFor(machine: PlacedShopObject.Machine, recipe: MachineRecipe, part: ShopProduct): Boolean {
        val recipeInput = recipe.inputs.firstOrNull { it.productId == part.productId } ?: return false
        val currentCount = recipeBuffers.ensureFor(machine.id).inputBuffer[part.productId] ?: 0
        return currentCount < max(recipeInput.quantity, access.floorTuning.machineInputBufferCap)
    }

    /**
     * The parts backed up without a gap behind the belt end at [terminus], nearest first. A machine
     * whose end part is surplus reaches past it into this queue. Otherwise the surplus would keep the
     * other input from the machine for good.
     */
    private fun queuedBehind(terminus: TileCoordinate): Sequence<ShopProduct> =
        grid.orderedBeltPaths.asSequence()
            .filter { it.lastOrNull() == terminus }
            .flatMap { path ->
                path.asReversed().asSequence()
                    .drop(1)
                    .map(access::productAtBeltTile)
                    .takeWhile { it != null }
                    .filterNotNull()
            }
            .filter { it.holderObjectId == null }

    private fun loadFromBelt(machine: PlacedShopObject.Machine, product: ShopProduct) {
        recipeBuffers.addInput(machine.id, product.productId, product.faultReason)
        access.removeProduct(product.id)
        events.publish {
            MachineInputLoadedEvent(
                machineId = machine.id,
                productInstanceId = product.id,
                productId = product.productId,
                source = MachineInputSource.BELT,
                levelId = it
            )
        }
    }

    /**
     * Walked by index over the live table rather than a copy of it: nothing on this path adds or
     * removes a recipe row — emptied rows are dropped later, in [RecipeStateCleanupSystem] — and the
     * copy ran every tick whether or not any machine had output waiting.
     */
    fun drainRecipeOutputs(workerProfilesById: Map<String, WorkerProfile>) {
        for (index in mutableMachineRecipeStates.indices) {
            val recipeState = mutableMachineRecipeStates[index]
            if (recipeState.outputQueue.isEmpty()) continue
            val machine = access.findObjectById(recipeState.machineId) as? PlacedShopObject.Machine ?: continue
            val machineSpec = machineSpecsById[machine.catalogId] ?: continue
            val outputAccess = access.slotPositionsFor(machine, MachineSlotType.BELT_OUTPUT).firstOrNull()?.accessTile

            val head = recipeState.outputQueue.first()
            val placed = when {
                outputAccess != null -> tryPlaceQueuedOnBelt(machine, head, outputAccess)
                machineSpec.manuality == Manuality.HUMAN_OPERATED ->
                    tryHandQueuedToWorker(machine, head)
                else -> tryDispenseQueuedToFloor(machine, head)
            }

            if (placed) {
                recipeBuffers.dropQueuedOutputHead(machine.id)
            }
        }
    }

    private fun tryPlaceQueuedOnBelt(
        machine: PlacedShopObject.Machine,
        head: QueuedMachineOutput,
        accessTile: TileCoordinate
    ): Boolean {
        if (accessTile !in grid.beltTiles) return false
        if (access.isOccupied(accessTile)) return false

        val placedOnBelt = ShopProduct(
            id = head.productInstanceId,
            productId = head.productId,
            sourceMachineId = machine.id,
            faultReason = head.faultReason,
            state = ShopProductState.ON_BELT,
            tile = accessTile
        )
        access.addProduct(placedOnBelt)
        events.publish {
            ProductPlacedOnBeltEvent(
                productInstanceId = head.productInstanceId,
                productId = head.productId,
                tile = accessTile,
                byObjectId = machine.id,
                levelId = it
            )
        }
        return true
    }

    private fun tryHandQueuedToWorker(
        machine: PlacedShopObject.Machine,
        head: QueuedMachineOutput
    ): Boolean {
        val worker = access.operatorWorkerForMachine(machine.id) ?: return false
        if (!access.isWorkerAtAssignedSlot(worker) || worker.carriedProductId != null) {
            return false
        }
        val handedOver = ShopProduct(
            id = head.productInstanceId,
            productId = head.productId,
            sourceMachineId = machine.id,
            faultReason = head.faultReason,
            state = ShopProductState.CARRIED,
            carrierWorkerId = worker.id,
            holderObjectId = worker.id
        )
        access.addProduct(handedOver)
        access.updateWorker(worker.id) {
            it.carriedProductId = head.productInstanceId
            it.movementPath = emptyList()
            it.movementProgress = 0f
        }
        events.publish {
            ProductHandedOverEvent(
                objectId = machine.id,
                giverRole = null,
                recipientObjectId = worker.id,
                recipientRole = worker.workerRole,
                productInstanceId = head.productInstanceId,
                productId = head.productId,
                levelId = it
            )
        }
        return true
    }

    private fun tryDispenseQueuedToFloor(
        machine: PlacedShopObject.Machine,
        head: QueuedMachineOutput
    ): Boolean {
        val outputTile = preferredAutomaticOutputTile(machine) ?: return false
        if (access.isOccupied(outputTile)) return false

        val ontoBelt = outputTile in grid.beltTiles
        val dispensed = ShopProduct(
            id = head.productInstanceId,
            productId = head.productId,
            sourceMachineId = machine.id,
            faultReason = head.faultReason,
            state = if (ontoBelt) ShopProductState.ON_BELT else ShopProductState.ON_FLOOR,
            tile = outputTile
        )
        access.addProduct(dispensed)
        events.publish {
            if (ontoBelt) {
                ProductPlacedOnBeltEvent(
                    productInstanceId = head.productInstanceId,
                    productId = head.productId,
                    tile = outputTile,
                    byObjectId = machine.id,
                    levelId = it
                )
            } else {
                ProductPlacedOnFloorEvent(
                    productInstanceId = head.productInstanceId,
                    productId = head.productId,
                    tile = outputTile,
                    byObjectId = machine.id,
                    levelId = it
                )
            }
        }
        return true
    }

    private fun preferredAutomaticOutputTile(machine: PlacedShopObject.Machine): TileCoordinate? {
        val machineTiles = access.occupiedTilesFor(machine)
        return machineTiles
            .flatMap(grid::orthogonalNeighbors)
            .distinct()
            .filter { it !in machineTiles && it !in grid.doorTiles && grid.isBuildable(it) }
            .minWithOrNull(
                compareBy<TileCoordinate> { distanceToNearestBeltTile(it) }
                    .thenByDescending { it.x }
                    .thenBy { abs(it.y - machine.position.y) }
            )
    }

    private fun distanceToNearestBeltTile(tile: TileCoordinate): Int = beltDistanceByTile.getOrPut(tile) {
        grid.beltTiles.minOfOrNull { beltTile -> tile.manhattanDistanceTo(beltTile) } ?: Int.MAX_VALUE
    }

    private fun rollFaultReason(
        machine: PlacedShopObject.Machine,
        machineSpec: MachineSpec,
        recipe: MachineRecipe,
        workerProfilesById: Map<String, WorkerProfile>
    ): ProductFaultReason? {
        if (machineSpec.manuality == Manuality.AUTOMATIC) {
            return if (chance.roll(ChanceKind.PRODUCTION_DEFECT, recipe.defectChance)) {
                ProductFaultReason.PRODUCTION_DEFECT
            } else {
                null
            }
        }

        val operatorWorker = access.operatorWorkerForMachine(machine.id) ?: return null
        val workerProfile = workerProfilesById[operatorWorker.catalogId] ?: return null
        val workerRoleProfile = workerProfile.profileFor(WorkerRole.PRODUCER_OPERATOR) ?: return null
        val condition = conditions.conditionOf(operatorWorker.id)
        val defectChance = condition.fixedDefectChance
            ?: workerRoleProfile.defectChance?.let { recipe.defectChance * it }

        return when {
            condition.canSabotage && chance.roll(ChanceKind.SABOTAGE, workerRoleProfile.sabotageChance) ->
                ProductFaultReason.SABOTAGE
            defectChance != null && chance.roll(ChanceKind.PRODUCTION_DEFECT, defectChance) ->
                ProductFaultReason.PRODUCTION_DEFECT
            else -> null
        }
    }

}

/**
 * Pulls belt items sitting on a machine's belt-input slot into its recipe input buffer. Scheduled
 * in [SimulationPhase.PRODUCTION] before [ProductionSystem.step] so an input that lands this frame
 * can start production this frame.
 */
internal class ProductionBeltIntakeSystem(private val production: ProductionSystem) : SimulationSystem {
    override val phase = SimulationPhase.PRODUCTION

    override fun step(context: SystemContext) = production.acceptBeltInputs()
}

/**
 * Places finished recipe outputs onto the belt / floor / operator. Scheduled in
 * [SimulationPhase.PRODUCTION] after [ProductionSystem.step] so an output completed this frame
 * leaves the machine this frame.
 */
internal class ProductionOutputSystem(private val production: ProductionSystem) : SimulationSystem {
    override val phase = SimulationPhase.PRODUCTION

    override fun step(context: SystemContext) = production.drainRecipeOutputs(context.workerProfilesById)
}

/**
 * Drops emptied [com.faultory.core.shop.MachineRecipeState] rows. Scheduled dead last in
 * [SimulationPhase.CLEANUP], once every system that read recipe state this frame has run.
 */
internal class RecipeStateCleanupSystem(private val recipeBuffers: MachineRecipeBuffers) : SimulationSystem {
    override val phase = SimulationPhase.CLEANUP

    override fun step(context: SystemContext) = recipeBuffers.pruneEmpty()
}
