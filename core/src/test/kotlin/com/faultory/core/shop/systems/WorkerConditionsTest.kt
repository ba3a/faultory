package com.faultory.core.shop.systems

import com.faultory.core.TestAssets
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.MachineSlotSpec
import com.faultory.core.content.MachineSlotType
import com.faultory.core.content.Manuality
import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.FloorTuning
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.ShopGrid
import com.faultory.core.shop.ShopProduct
import com.faultory.core.shop.ShopProductState
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.plus
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** What production and QA make of the condition of a worker. */
class WorkerConditionsTest {
    private val catalog = FileSystemContentSource(TestAssets.root).load().shopCatalog
    private val profiles = catalog.workers.associateBy { it.id }
    private val staffedGate = catalog.machines.first { it.id == "camera-gate" }.let { gate ->
        gate.copy(
            id = "staffed-gate",
            manuality = Manuality.HUMAN_OPERATED,
            slots = gate.slots + MachineSlotSpec(0, 0, Orientation.SOUTH, MachineSlotType.OPERATOR),
            minimumOperatorWorkerIds = listOf("target-intern"),
            qaProfile = checkNotNull(gate.qaProfile).copy(inspectionDurationSeconds = 10f, detectionAccuracy = 0.8f)
        )
    }
    private val rolls = mutableListOf<Pair<ChanceKind, Float>>()
    private val chance = chanceOracle { kind, probability -> false.also { rolls += kind to probability } }

    private fun stateOf(
        vararg placements: PlacedShopObject,
        products: List<ShopProduct> = emptyList()
    ) = ShopFloorState(
        grid = ShopGrid(
            ShopBlueprint(
                id = "conditions-test",
                qualityThresholdPercent = 65f,
                shiftLengthSeconds = 60f,
                conveyorBelts = listOf(ConveyorBelt("belt", listOf(beltTile, TileCoordinate(10, 8))))
            )
        ),
        machineSpecsById = (catalog.machines + staffedGate).associateBy { it.id },
        productDefinitionsById = emptyMap(),
        floorTuning = FloorTuning(),
        snapshot = ShopFloorSnapshot(placements = placements.toList(), products = products)
    )

    private fun progressOfPress(conditions: WorkerConditions): Float {
        val press = PlacedShopObject.Machine("press", "wheel-press", TileCoordinate(5, 5), Orientation.NORTH)
        val operator = PlacedShopObject.Worker(
            id = "operator",
            catalogId = "target-intern",
            position = press.position + Orientation.NORTH.step(),
            assignedMachineId = press.id,
            assignedSlotIndex = 0
        )
        val state = stateOf(press, operator)
        val buffers = MachineRecipeBuffers(state)
        val production = ProductionSystem(state, buffers, Random(1), chance = chance, conditions = conditions)
        repeat(2) { production.update(1f, profiles) }
        return checkNotNull(state.machineProductionStateFor(press.id)).progressSeconds
    }

    private fun inspectAtPost(conditions: WorkerConditions): Float = inspect(
        conditions,
        PlacedShopObject.Worker(
            id = "inspector",
            catalogId = "target-intern",
            position = beltTile + Orientation.SOUTH.step(),
            orientation = Orientation.NORTH,
            qaPostTile = beltTile + Orientation.SOUTH.step()
        )
    )

    private fun inspectAtGate(conditions: WorkerConditions): Float {
        val gate = PlacedShopObject.Machine(
            "gate",
            staffedGate.id,
            beltTile + Orientation.SOUTH.step(),
            Orientation.NORTH
        )
        val operator = PlacedShopObject.Worker(
            id = "operator",
            catalogId = "target-intern",
            position = gate.position + Orientation.SOUTH.step(),
            assignedMachineId = gate.id,
            assignedSlotIndex = 0
        )
        return inspect(conditions, gate, operator)
    }

    private fun inspect(conditions: WorkerConditions, vararg placements: PlacedShopObject): Float {
        val faulty = ShopProduct(
            "product-1",
            "wheel",
            "press",
            ProductFaultReason.PRODUCTION_DEFECT,
            ShopProductState.ON_BELT,
            tile = beltTile
        )
        val state = stateOf(*placements, products = listOf(faulty))
        val posts = QaPostLocator(state, state, state)
        val qa = QaSystem(state, posts, Random(1), chance = chance, conditions = conditions)
        qa.update(1f, profiles)
        val progress = state.qaInspectionStates.single().progressSeconds
        qa.update(100f, profiles)
        return progress
    }

    @Test
    fun `a speed factor slows the machine of its operator`() {
        assertEquals(1f, progressOfPress(WorkerConditions.NONE))
        assertEquals(0.5f, progressOfPress { WorkerCondition(speedFactor = 0.5f) })
    }

    @Test
    fun `a fixed defect chance replaces the product of recipe and worker, and draws no sabotage`() {
        progressOfPress { WorkerCondition(fixedDefectChance = 0.6f, canSabotage = false) }

        assertEquals(listOf(ChanceKind.PRODUCTION_DEFECT to 0.6f), rolls.take(1))
        assertEquals(emptyList(), rolls.filter { it.first == ChanceKind.SABOTAGE })
    }

    @Test
    fun `an inspector is slowed down and finds fewer faults`() {
        assertEquals(1f, inspectAtPost(WorkerConditions.NONE))
        assertEquals(0.5f, inspectAtPost { WorkerCondition(speedFactor = 0.5f, detectionFactor = 0.5f) })

        assertEquals(listOf(ChanceKind.QA_DETECTION to 0.55f, ChanceKind.QA_DETECTION to 0.275f), rolls)
    }

    @Test
    fun `the operator of a QA machine passes a condition on to its inspections`() {
        assertEquals(1f, inspectAtGate(WorkerConditions.NONE))
        assertEquals(0.5f, inspectAtGate { WorkerCondition(speedFactor = 0.5f, detectionFactor = 0.5f) })

        assertEquals(listOf(ChanceKind.QA_DETECTION to 0.8f, ChanceKind.QA_DETECTION to 0.4f), rolls)
    }

    @Test
    fun `several sources make one condition`() {
        val tipsy = WorkerConditions { WorkerCondition(0.5f, 0.6f, canSabotage = false, detectionFactor = 0.5f) }
        val inspected = WorkerConditions { WorkerCondition(speedFactor = 0.5f) }

        assertEquals(WorkerCondition.NONE, CombinedConditions(WorkerConditions.NONE).conditionOf("worker"))
        assertEquals(
            WorkerCondition(0.25f, 0.6f, canSabotage = false, detectionFactor = 0.5f),
            CombinedConditions(inspected, tipsy).conditionOf("worker")
        )
    }

    private companion object {
        val beltTile = TileCoordinate(3, 8)
    }
}
