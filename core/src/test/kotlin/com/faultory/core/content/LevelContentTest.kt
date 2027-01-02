package com.faultory.core.content

import com.faultory.core.TestAssets
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.systems.ProductionDayDirector
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** No level offers an item or an upgrade that cannot do useful work there. */
class LevelContentTest {
    private val content = FileSystemContentSource(TestAssets.root).load()

    private val press = producer("press", output = "wheel", operators = listOf("hand"), upgrade = "auto-press")
    private val autoPress = producer("auto-press", output = "wheel")
    private val mill = producer("mill", output = "gear")
    private val station = producer("station", output = "servo", inputs = listOf("wheel", "gear"))
    private val gate = qa("gate", listOf("wheel"), upgrade = "scale")
    private val scale = qa("scale", listOf("gear"))

    private val anyGate = qa("any-gate", emptyList())

    private val catalog = ShopCatalog(
        workers = listOf(
            worker("hand", upgrade = "veteran"),
            worker("veteran", upgrade = "master"),
            worker("master"),
            worker("guard", role = WorkerRole.SECURITY)
        ),
        machines = listOf(press, autoPress, mill, station, gate, scale, anyGate),
        products = emptyList()
    )

    @Test
    fun `every shipped level offers only items that can work there`() {
        val levels = content.levelCatalog.levels
        val problems = levels.flatMap { LevelContentCheck.problems(it, levels, content.shopCatalog) }

        assertEquals(emptyList(), problems)
    }

    @Test
    fun `one faulty product at the one-star volume fails no level`() {
        content.levelCatalog.levels.forEach { level ->
            val director = ProductionDayDirector(
                shiftLengthSeconds = 1f,
                starThresholds = level.starThresholds,
                qualityThresholdPercent = content.blueprintFor(level).qualityThresholdPercent,
                targetProductIds = level.targetProductIds
            )
            val product = level.targetProductIds.firstOrNull() ?: "wheel"

            repeat(level.starThresholds.oneStar) { director.recordShipment(product, faultReason = null) }
            director.recordShipment(product, ProductFaultReason.PRODUCTION_DEFECT)

            assertTrue(director.hasPassed, "${level.id}: ${director.failureCauses}")
        }
    }

    @Test
    fun `a worker upgrade costs less than two of the worker it upgrades`() {
        val workers = content.shopCatalog.workers.associateBy { it.id }
        val tooExpensive = workers.values.flatMap { worker ->
            listOfNotNull(worker.upgradeTree?.leftUpgradeId, worker.upgradeTree?.rightUpgradeId)
                .filter { it.isNotEmpty() }
                .filter { workers.getValue(it).hireCost >= 2 * worker.hireCost }
                .map { "${worker.id} -> $it" }
        }

        assertEquals(emptyList(), tooExpensive)
    }

    @Test
    fun `Wheel Works does not offer the weight checker and has no upgrades`() {
        val wheelWorks = content.levelCatalog.levels.single { it.id == "wheel-works" }

        assertTrue("weight-checker" !in wheelWorks.availableMachineIds)
        assertEquals(emptyList(), wheelWorks.availableUpgradeIds)
    }

    @Test
    fun `the levels are shipped in play order, each recommending the next`() {
        val levels = content.levelCatalog.levels

        assertEquals(PLAY_ORDER, levels.map { it.id })
        assertEquals(PLAY_ORDER.drop(1) + null, levels.map { it.recommendedNextLevelId })
    }

    @Test
    fun `no shipped level offers both the wheel press and the spring coiler`() {
        val both = content.levelCatalog.levels.filter {
            it.availableMachineIds.containsAll(listOf("wheel-press", "spring-coiler"))
        }

        assertEquals(emptyList(), both)
    }

    @Test
    fun `a target that the level only receives or lacks is a problem`() {
        val source = level(id = "source", workers = listOf("hand"), machines = listOf("press"))
        val level = level(machines = listOf("mill"), supplying = listOf("source"))
            .copy(targetProductIds = listOf("gear", "wheel"))

        assertEquals(
            listOf(LevelContentProblem.UnmadeTarget("level", "wheel")),
            LevelContentCheck.problems(level, listOf(source, level), catalog)
        )
    }

    @Test
    fun `a QA machine that accepts no product of the level is unusable`() {
        val level = level(workers = listOf("hand"), machines = listOf("press", "scale"))

        assertEquals(listOf(LevelContentProblem.UnusableQaMachine("level", "scale")), problemsOf(level))
    }

    @Test
    fun `a QA machine with no product list accepts every product`() {
        val level = level(workers = listOf("hand"), machines = listOf("press", "any-gate"))

        assertEquals(emptyList(), problemsOf(level))
    }

    @Test
    fun `an upgrade QA machine is checked like an offered one`() {
        val level = level(workers = listOf("hand"), machines = listOf("press", "gate"), upgrades = listOf("scale"))

        assertEquals(listOf(LevelContentProblem.UnusableQaMachine("level", "scale")), problemsOf(level))
    }

    @Test
    fun `an input that is neither made nor supplied is a problem`() {
        val level = level(machines = listOf("mill", "station"))

        assertEquals(listOf(LevelContentProblem.UnmadeInput("level", "station", "wheel")), problemsOf(level))
    }

    @Test
    fun `a supplying level provides what it makes and what it receives`() {
        val source = level(id = "source", workers = listOf("hand"), machines = listOf("press"))
        val relay = level(id = "relay", supplying = listOf("source"))
        val level = level(machines = listOf("mill", "station"), supplying = listOf("relay"))

        assertEquals(emptyList(), LevelContentCheck.problems(level, listOf(source, relay, level), catalog))
    }

    @Test
    fun `levels that supply each other do not loop`() {
        val other = level(id = "other", supplying = listOf("level"))
        val level = level(machines = listOf("mill", "station"), supplying = listOf("other"))

        assertEquals(
            listOf(LevelContentProblem.UnmadeInput("level", "station", "wheel")),
            LevelContentCheck.problems(level, listOf(other, level), catalog)
        )
    }

    @Test
    fun `an upgrade target counts as a product the level makes`() {
        val level = level(
            workers = listOf("hand"),
            machines = listOf("press", "gate"),
            upgrades = listOf("auto-press")
        )

        assertEquals(emptyList(), problemsOf(level))
    }

    @Test
    fun `a machine that no offered worker can operate is unstaffable`() {
        val level = level(workers = listOf("guard"), machines = listOf("press"))

        assertEquals(listOf(LevelContentProblem.UnstaffableMachine("level", "press")), problemsOf(level))
    }

    @Test
    fun `an upgrade that no offered item leads to is unreachable`() {
        val level = level(workers = listOf("hand"), machines = listOf("mill"), upgrades = listOf("auto-press"))

        assertEquals(listOf(LevelContentProblem.UnreachableUpgrade("level", "auto-press")), problemsOf(level))
    }

    @Test
    fun `an upgrade is reachable only through upgrades the level allows`() {
        val skipped = level(workers = listOf("hand"), upgrades = listOf("master"))
        val chained = level(workers = listOf("hand"), upgrades = listOf("veteran", "master"))

        assertEquals(listOf(LevelContentProblem.UnreachableUpgrade("level", "master")), problemsOf(skipped))
        assertEquals(emptyList(), problemsOf(chained))
    }

    private companion object {
        val PLAY_ORDER = listOf(
            "wheel-works",
            "cat-visit",
            "spring-shop",
            "gear-hall",
            "servo-rush",
            "office-party",
            "safety-audit",
            "agent-visit",
            "system-update",
            "protest-day"
        )
    }

    private fun problemsOf(level: LevelDefinition) = LevelContentCheck.problems(level, listOf(level), catalog)

    private fun level(
        id: String = "level",
        workers: List<String> = emptyList(),
        machines: List<String> = emptyList(),
        upgrades: List<String> = emptyList(),
        supplying: List<String> = emptyList()
    ) = LevelDefinition(
        id = id,
        shopAssetPath = "shops/$id.json",
        starThresholds = LevelStarThresholds(1, 2, 3),
        supplyingLevelIds = supplying,
        availableWorkerIds = workers,
        availableMachineIds = machines,
        availableUpgradeIds = upgrades
    )

    private fun worker(id: String, role: WorkerRole = WorkerRole.PRODUCER_OPERATOR, upgrade: String? = null) =
        WorkerProfile(
            id = id,
            level = 1,
            hireCost = 10,
            walkSpeed = 100f,
            skin = id,
            roleProfiles = listOf(WorkerRoleProfile(role = role, taskDurationSeconds = 1f)),
            upgradeTree = upgrade?.let { BinaryUpgradeTree(leftUpgradeId = it) }
        )

    private fun producer(
        id: String,
        output: String,
        inputs: List<String> = emptyList(),
        operators: List<String> = emptyList(),
        upgrade: String? = null
    ) = MachineSpec(
        id = id,
        level = 1,
        type = MachineType.PRODUCER,
        manuality = if (operators.isEmpty()) Manuality.AUTOMATIC else Manuality.HUMAN_OPERATED,
        skin = id,
        minimumOperatorWorkerIds = operators,
        installCost = 10,
        operationDurationSeconds = 1f,
        upgradeTree = upgrade?.let { BinaryUpgradeTree(leftUpgradeId = it) },
        recipe = MachineRecipe(
            inputs = inputs.map { RecipeInput(it, 1) },
            outputProductId = output,
            durationSeconds = 1f,
            defectChance = 0f
        )
    )

    private fun qa(id: String, productIds: List<String>, upgrade: String? = null) = MachineSpec(
        id = id,
        level = 1,
        type = MachineType.QA,
        manuality = Manuality.AUTOMATIC,
        skin = id,
        productIds = productIds,
        installCost = 10,
        operationDurationSeconds = 1f,
        upgradeTree = upgrade?.let { BinaryUpgradeTree(leftUpgradeId = it) }
    )
}
