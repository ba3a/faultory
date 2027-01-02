package com.faultory.core.content

import com.faultory.core.encounters.Condition
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.plus
import kotlinx.serialization.Serializable

/** The one QA acceptance rule, for machines and workers: an empty list accepts every product. */
fun qaAccepts(acceptedProductIds: Collection<String>, productId: String): Boolean =
    acceptedProductIds.isEmpty() || productId in acceptedProductIds

@Serializable
data class MachineSpec(
    val id: String,
    val level: Int,
    val type: MachineType,
    val manuality: Manuality,
    val skin: String,
    val productIds: List<String> = emptyList(),
    val shape: List<MachineShapeTile> = listOf(MachineShapeTile(0, 0)),
    val slots: List<MachineSlotSpec> = emptyList(),
    val minimumOperatorWorkerIds: List<String> = emptyList(),
    val installCost: Int,
    val operationDurationSeconds: Float,
    val unlockCondition: Condition = Condition.Always,
    val upgradeTree: BinaryUpgradeTree? = null,
    val qaProfile: QaMachineProfile? = null,
    val recipe: MachineRecipe? = null,
    /** What a [MachineType.FIXTURE] does on the floor. */
    val fixtureProfile: FixtureProfile? = null
) {
    init {
        require(slots.count { it.type == MachineSlotType.BELT_OUTPUT } <= 1) {
            "Machine $id may not declare more than one BELT_OUTPUT slot"
        }
        require(type != MachineType.PRODUCER || recipe != null) {
            "PRODUCER machine $id requires a recipe"
        }
        require(type != MachineType.FIXTURE || fixtureProfile != null) {
            "FIXTURE machine $id requires a fixtureProfile"
        }
    }

    fun acceptsProduct(productId: String): Boolean = qaAccepts(productIds, productId)

    fun hasBeltSlots(): Boolean {
        return slots.any { it.type == MachineSlotType.BELT_INPUT || it.type == MachineSlotType.BELT_OUTPUT }
    }

    fun requiresOperator(): Boolean {
        return manuality == Manuality.HUMAN_OPERATED
    }

    /** Whether it makes or inspects products by itself. */
    fun isAutomated(): Boolean = !requiresOperator() && when (type) {
        MachineType.PRODUCER, MachineType.QA -> true
        MachineType.SECURITY_CAMERA, MachineType.FIXTURE -> false
    }

    fun requiredOperatorRole(): WorkerRole? {
        if (!requiresOperator()) {
            return null
        }

        return when (type) {
            MachineType.PRODUCER -> WorkerRole.PRODUCER_OPERATOR
            MachineType.QA -> WorkerRole.QA
            MachineType.SECURITY_CAMERA, MachineType.FIXTURE -> WorkerRole.SECURITY
        }
    }

    fun canBeOperatedBy(
        worker: WorkerProfile,
        workersById: Map<String, WorkerProfile>
    ): Boolean {
        if (!requiresOperator()) {
            return false
        }

        val requiredRole = requiredOperatorRole() ?: return false
        if (worker.profileFor(requiredRole) == null) {
            return false
        }

        return minimumOperatorWorkerIds.any { rootWorkerId ->
            worker.isSameOrHigherOnUpgradeBranch(rootWorkerId, workersById)
        }
    }

    fun canAcceptOperator(
        worker: WorkerProfile,
        workersById: Map<String, WorkerProfile>
    ): Boolean {
        return canBeOperatedBy(worker, workersById)
    }

    fun producedProductId(): String? = recipe?.outputProductId

    fun occupiedTiles(
        anchorTile: TileCoordinate,
        orientation: Orientation
    ): Set<TileCoordinate> {
        return shape
            .map { anchorTile + orientation.rotate(it.asTileCoordinate()) }
            .toSet()
    }

    fun slotPositions(
        anchorTile: TileCoordinate,
        orientation: Orientation,
        type: MachineSlotType? = null
    ): List<MachineSlotPosition> {
        return slots
            .asSequence()
            .filter { slot -> type == null || slot.type == type }
            .mapIndexed { slotIndex, slot ->
                val rotatedLocalTile = orientation.rotate(slot.asTileCoordinate())
                val machineTile = anchorTile + rotatedLocalTile
                val worldSide = orientation.rotate(slot.side)
                MachineSlotPosition(
                    slotIndex = slotIndex,
                    type = slot.type,
                    machineTile = machineTile,
                    accessTile = machineTile + worldSide.step(),
                    side = worldSide
                )
            }
            .toList()
    }
}

@Serializable
enum class MachineType {
    PRODUCER,
    QA,
    SECURITY_CAMERA,

    /**
     * A counter item: it makes and inspects nothing, and acts on visitors and workers around it.
     * Every level sells it once its condition holds, so no level lists it.
     */
    FIXTURE
}

@Serializable
enum class Manuality {
    HUMAN_OPERATED,
    AUTOMATIC
}

@Serializable
data class QaMachineProfile(
    val inspectionDurationSeconds: Float,
    val detectionAccuracy: Float,
    val falsePositiveChance: Float = 0f,
    val faultyProductStrategy: FaultyProductStrategy
)
