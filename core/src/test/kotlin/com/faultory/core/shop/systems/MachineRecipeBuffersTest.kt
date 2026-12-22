package com.faultory.core.shop.systems

import com.faultory.core.content.MachineRecipe
import com.faultory.core.content.RecipeInput
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.ShopGrid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MachineRecipeBuffersTest {
    private val buffers = MachineRecipeBuffers(
        ShopFloorState(
            grid = ShopGrid(
                ShopBlueprint(
                    id = "recipe-buffers-test",
                    displayName = "Recipe Buffers Test",
                    qualityThresholdPercent = 90f,
                    shiftLengthSeconds = 60f,
                    conveyorBelts = emptyList(),
                    machineSlots = emptyList(),
                    workerSpawnPoints = emptyList()
                )
            ),
            machineSpecsById = emptyMap(),
            productDefinitionsById = emptyMap(),
            snapshot = ShopFloorSnapshot()
        )
    )

    @Test
    fun `consuming takes the worst faults first and leaves the rest for later batches`() {
        val recipe = MachineRecipe(
            inputs = listOf(RecipeInput("steel", quantity = 2)),
            outputProductId = "wheel",
            durationSeconds = 1f
        )
        listOf(
            null,
            ProductFaultReason.PRODUCTION_DEFECT,
            null,
            ProductFaultReason.SABOTAGE,
            ProductFaultReason.PRODUCTION_DEFECT,
            null
        ).forEach { buffers.addInput("machine-1", "steel", it) }

        assertEquals(ProductFaultReason.SABOTAGE, buffers.consumeInputs("machine-1", recipe))
        assertEquals(ProductFaultReason.PRODUCTION_DEFECT, buffers.consumeInputs("machine-1", recipe))
        assertEquals(null, buffers.consumeInputs("machine-1", recipe))
        assertTrue(buffers.stateFor("machine-1")!!.inputFaults.isEmpty())
    }
}
