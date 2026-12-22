package com.faultory.core.content

import com.faultory.core.config.FaultoryJson
import com.faultory.core.encounters.Condition
import com.faultory.core.shop.ShopBlueprint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.decodeFromString

class CatalogStructureTest {
    @Test
    fun `shop catalog exposes worker role profiles and unified machine specs`() {
        val rawJson = assetText("content", "shop-catalog.json")
        val catalog = FaultoryJson.instance.decodeFromString<ShopCatalog>(rawJson)

        val producerMachine = assertNotNull(catalog.machines.firstOrNull { it.id == "wheel-press" })
        assertEquals(1, producerMachine.level)
        assertEquals(MachineType.PRODUCER, producerMachine.type)
        assertEquals(Manuality.HUMAN_OPERATED, producerMachine.manuality)
        assertTrue(producerMachine.minimumOperatorWorkerIds.contains("line-inspector"))
        val producerUpgradeTree = assertNotNull(producerMachine.upgradeTree)
        assertEquals("auto-wheel-press", producerUpgradeTree.leftUpgradeId)
        assertNull(producerUpgradeTree.rightUpgradeId)
        val producerRecipe = assertNotNull(producerMachine.recipe)
        assertEquals("wheel", producerRecipe.outputProductId)
        assertEquals(1, producerMachine.shape.size)
        assertEquals(MachineSlotType.OPERATOR, producerMachine.slots.single().type)
        assertEquals(0.18f, producerRecipe.defectChance)
        assertIs<Condition.Always>(producerMachine.unlockCondition)

        val qaMachine = assertNotNull(catalog.machines.firstOrNull { it.id == "camera-gate" })
        assertEquals(1, qaMachine.level)
        assertEquals(MachineType.QA, qaMachine.type)
        assertEquals(Manuality.AUTOMATIC, qaMachine.manuality)
        val qaUpgradeTree = assertNotNull(qaMachine.upgradeTree)
        assertEquals("spectral-camera-gate", qaUpgradeTree.leftUpgradeId)
        assertEquals("multi-angle-camera-gate", qaUpgradeTree.rightUpgradeId)
        assertTrue(qaMachine.productIds.contains("servo"))
        assertEquals(2, qaMachine.shape.size)
        assertEquals(MachineSlotType.QA, qaMachine.slots.single().type)
        val qaMachineProfile = assertNotNull(qaMachine.qaProfile)
        assertEquals(0.8f, qaMachineProfile.inspectionDurationSeconds)
        assertEquals(0.86f, qaMachineProfile.detectionAccuracy)
        assertEquals(FaultyProductStrategy.DESTROY, qaMachineProfile.faultyProductStrategy)

        val worker = assertNotNull(catalog.workers.firstOrNull { it.id == "line-inspector" })
        assertEquals(1, worker.level)
        val workerUpgradeTree = assertNotNull(worker.upgradeTree)
        assertEquals("line-inspector-lead", workerUpgradeTree.leftUpgradeId)
        assertEquals("line-inspector-rover", workerUpgradeTree.rightUpgradeId)
        assertEquals(0.05f, assertNotNull(worker.profileFor(WorkerRole.PRODUCER_OPERATOR)).sabotageChance)
        val workerQaProfile = assertNotNull(worker.profileFor(WorkerRole.QA))
        assertEquals(1.5f, workerQaProfile.inspectionDurationSeconds)
        assertEquals(0.84f, workerQaProfile.detectionAccuracy)
        assertEquals(FaultyProductStrategy.HAND_TO_PRODUCER, workerQaProfile.faultyProductStrategy)
        assertIs<Condition.Always>(worker.unlockCondition)

        val lockedWorker = assertNotNull(catalog.workers.firstOrNull { it.id == "line-inspector-lead" })
        val lockedWorkerCondition = assertIs<Condition.LevelCompleted>(lockedWorker.unlockCondition)
        assertEquals("wheel-works", lockedWorkerCondition.levelId)
    }

    @Test
    fun `level catalog exposes bank inventories and unlock conditions`() {
        val rawJson = assetText("content", "levels.json")
        val levelCatalog = FaultoryJson.instance.decodeFromString<LevelCatalog>(rawJson)

        val wheelWorksLevel = assertNotNull(levelCatalog.levels.firstOrNull { it.id == "wheel-works" })
        assertEquals(3, wheelWorksLevel.starThresholds.oneStar)
        assertEquals(6, wheelWorksLevel.starThresholds.twoStar)
        assertEquals(9, wheelWorksLevel.starThresholds.threeStar)
        assertEquals("servo-rush", wheelWorksLevel.recommendedNextLevelId)
        assertTrue(wheelWorksLevel.availableWorkerIds.contains("line-inspector"))
        assertTrue(wheelWorksLevel.availableMachineIds.contains("wheel-press"))
        assertIs<Condition.Always>(wheelWorksLevel.unlockCondition)

        val servoRushLevel = assertNotNull(levelCatalog.levels.firstOrNull { it.id == "servo-rush" })
        val servoRushCondition = assertIs<Condition.LevelCompleted>(servoRushLevel.unlockCondition)
        assertEquals("wheel-works", servoRushCondition.levelId)
        assertEquals(1, servoRushCondition.minStars)
    }

    @Test
    fun `shop blueprint starts with an empty floor`() {
        val rawJson = assetText("shops", "wheel-works.json")
        val blueprint = FaultoryJson.instance.decodeFromString<ShopBlueprint>(rawJson)

        assertTrue(blueprint.machineSlots.isEmpty())
        assertTrue(blueprint.workerSpawnPoints.isEmpty())
    }

    private fun assetText(vararg segments: String): String {
        val path = segments.joinToString("/")
        return checkNotNull(javaClass.classLoader.getResourceAsStream(path)) {
            "Test resource not found: $path"
        }.bufferedReader(Charsets.UTF_8).readText()
    }
}
