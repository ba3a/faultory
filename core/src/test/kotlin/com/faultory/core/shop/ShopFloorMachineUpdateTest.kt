package com.faultory.core.shop

import com.faultory.core.TestAssets
import com.faultory.core.capture.ScriptedChanceOracle
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.LevelWave
import com.faultory.core.content.WaveContent
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.content.WorkerRoleProfile
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.MachineUpdateEndedEvent
import com.faultory.core.encounters.MachineUpdateStartedEvent
import com.faultory.core.encounters.ProductionStartedEvent
import com.faultory.core.encounters.QaInspectionCompletedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.WorkerEnteredMachineEvent
import com.faultory.core.encounters.WorkerLeftBeltEvent
import com.faultory.core.encounters.WorkerLeftMachineEvent
import com.faultory.core.shop.pathfinding.BeltTraversal
import com.faultory.core.shop.systems.ChanceKind
import com.faultory.core.shop.systems.ChanceOracle
import com.faultory.core.shop.systems.RandomChanceOracle
import com.faultory.core.shop.systems.WaveSchedule
import com.faultory.core.shop.systems.chanceOracle
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The update that a wave brings: which machines it stops, when, and what becomes of them. */
class ShopFloorMachineUpdateTest {
    private val shopCatalog = FileSystemContentSource(TestAssets.root).load().shopCatalog
    private val rider = WorkerProfile(
        RIDER, level = 1, hireCost = 0, walkSpeed = 160f, skin = "",
        listOf(WorkerRoleProfile(WorkerRole.VISITOR, taskDurationSeconds = 0f, beltTraversal = BeltTraversal.CARRIED))
    )
    private val profiles = (shopCatalog.workers + rider).associateBy { it.id }
    private val servoSpec = shopCatalog.machines.single { it.id == "servo-station" }
    private val machinesById = (
        shopCatalog.machines + servoSpec.copy(id = SLOW, recipe = servoSpec.recipe?.copy(durationSeconds = 5f))
    ).associateBy { it.id }

    private inner class Rig(
        snapshot: ShopFloorSnapshot,
        waves: List<LevelWave> = listOf(update()),
        seed: Int = 1,
        belts: List<ConveyorBelt> = listOf(belt("belt", 0, 29)),
        elapsedSeconds: Float = 0f,
        chance: (Random) -> ChanceOracle = ::RandomChanceOracle
    ) {
        val log = mutableListOf<Pair<Float, GameEvent>>()
        var seconds = elapsedSeconds
        private val random = Random(seed)
        val floor = ShopFloor(
            blueprint = ShopBlueprint(
                id = "update-test",
                qualityThresholdPercent = 65f,
                shiftLengthSeconds = 300f,
                floor = TileRect(0, 0, 30, 12),
                conveyorBelts = belts
            ),
            machineSpecsById = machinesById,
            snapshot = snapshot,
            waveSchedule = WaveSchedule(waves, initialElapsedSeconds = elapsedSeconds),
            random = random,
            chanceOracle = chance(random),
            events = ShopFloorEvents { "test" }.apply { observe { log += seconds to it } }
        )

        val updates get() = floor.snapshot().machineUpdates

        fun step() {
            seconds += STEP
            floor.update(STEP, profiles)
        }

        fun run(duration: Float) = repeat((duration / STEP).toInt()) { step() }

        fun runUntil(limitSeconds: Float = 90f, isDone: () -> Boolean) {
            val end = seconds + limitSeconds
            while (!isDone() && seconds < end) step()
            assertTrue(isDone(), "not within $limitSeconds s: ${floor.snapshot()}")
        }

        inline fun <reified T : GameEvent> all(): List<Pair<Float, T>> =
            log.mapNotNull { (at, event) -> (event as? T)?.let { at to it } }

        /** The machines that stopped at one time, for each time in turn. */
        fun stops(): List<Set<String>> = all<MachineUpdateStartedEvent>()
            .groupBy({ it.first }, { it.second.machineId }).values.map { it.toSet() }
    }

    private fun update(start: Float = 1f, id: String = "update") =
        LevelWave(id, start, warningSeconds = 0.5f, content = WaveContent.MachineUpdate())

    private fun belt(id: String, from: Int, to: Int) =
        ConveyorBelt(id, listOf(TileCoordinate(from, 5), TileCoordinate(to, 5)))

    private fun machine(id: String, catalogId: String, x: Int, y: Int = 6) =
        PlacedShopObject.Machine(id, catalogId, TileCoordinate(x, y), Orientation.NORTH)

    private fun presses(count: Int) = List(count) { machine("auto-$it", "auto-wheel-press", 2 * it) }

    private fun floorOf(vararg units: PlacedShopObject) = ShopFloorSnapshot(placements = units.toList(), cash = 1000)

    private fun floorOf(units: List<PlacedShopObject>) = floorOf(*units.toTypedArray())

    private val automatic = presses(6) + machine("gate", "camera-gate", 20)
    private val others = listOf(
        machine("press", "wheel-press", 14, 8),
        machine("camera", "security-camera", 18, 9),
        machine("robot", "scrap-robot", 22, 9),
        machine("barrel", "leaky-barrel", 25, 9)
    )

    // --- the groups ---

    @Test
    fun `an update stops each automatic machine once, a group after the other for 15 s each, and nothing else`() {
        val rig = Rig(floorOf(automatic + others))
        val halted = HashMap<String, Int>()
        while (rig.seconds < 50f) {
            rig.step()
            (automatic + others).filter { rig.floor.isHalted(it.id) }.forEach { halted.merge(it.id, 1, Int::plus) }
        }

        assertEquals(listOf(3, 2, 2), rig.stops().map { it.size }, "the first group has the extra machine")
        assertEquals(automatic.map { it.id }.toSet(), rig.stops().flatten().toSet())
        val starts = rig.all<MachineUpdateStartedEvent>().map { it.first }.distinct()
        listOf(1f, 16f, 31f).zip(starts).forEach { (expected, actual) -> assertEquals(expected, actual, 2 * STEP) }
        assertEquals(automatic.map { it.id }.toSet(), halted.keys)
        halted.values.forEach { assertEquals(15f, it * STEP, 2 * STEP) }
        assertEquals(7, rig.all<MachineUpdateEndedEvent>().map { it.second.machineId }.distinct().size)
        assertTrue(rig.updates.isEmpty())
    }

    @Test
    fun `fewer machines than groups, or none, leave no group empty`() {
        assertEquals(listOf(1, 1), Rig(floorOf(presses(2))).apply { run(50f) }.stops().map { it.size })

        val nothing = Rig(floorOf(others))
        nothing.run(5f)
        assertTrue(nothing.updates.isEmpty() && nothing.stops().isEmpty())
    }

    @Test
    fun `the same seed gives the same groups, and another seed others`() {
        fun groups(seed: Int) = Rig(floorOf(automatic), seed = seed).apply { run(2f) }.updates.single().groups

        assertEquals(groups(seed = 3), groups(seed = 3))
        assertNotEquals(1, (1..10).map(::groups).distinct().size)
    }

    @Test
    fun `the order comes from the chance source, whatever capture mode forces`() {
        val first = Rig(floorOf(presses(3)), chance = { chanceOracle { _, _ -> false } }).apply { run(2f) }
        assertEquals(listOf(listOf("auto-0"), listOf("auto-1"), listOf("auto-2")), first.updates.single().groups)
        val last = Rig(floorOf(presses(3)), chance = { chanceOracle(pick = { it - 1 }) { _, _ -> false } })
        last.run(2f)
        assertEquals(listOf(listOf("auto-2"), listOf("auto-1"), listOf("auto-0")), last.updates.single().groups)

        val forced = Rig(floorOf(automatic), chance = { random ->
            ScriptedChanceOracle(RandomChanceOracle(random)).apply {
                ChanceKind.entries.forEach { forceStanding(it, outcome = true) }
            }
        })
        forced.run(50f)
        assertEquals(automatic.map { it.id }.toSet(), forced.stops().flatten().toSet())
    }

    @Test
    fun `updates that overlap stop their machines each on its own`() {
        val rig = Rig(floorOf(presses(3)), waves = listOf(update(1f, "one"), update(8f, "two")))
        rig.run(60f)
        assertEquals(6, rig.all<MachineUpdateStartedEvent>().size)
        assertEquals(6, rig.all<MachineUpdateEndedEvent>().size)
        assertTrue(rig.updates.isEmpty() && presses(3).none { rig.floor.isHalted(it.id) })
    }

    // --- a stopped machine ---

    @Test
    fun `a stopped machine keeps its parts and its progress and then finishes the batch`() {
        val stock = MachineRecipeState("slow", inputBuffer = mutableMapOf("spring" to 2, "gear" to 1))
        val rig = Rig(
            floorOf(machine("slow", SLOW, 10, 5)).copy(
                machineProductionStates = listOf(MachineProductionState("slow", "batch-1", "servo")),
                machineRecipeStates = listOf(stock)
            ),
            belts = listOf(belt("in", 5, 9), belt("out", 11, 29))
        )
        rig.runUntil { rig.floor.isHalted("slow") }
        val batch = assertNotNull(rig.floor.machineProductionStateFor("slow")).copy()
        val parts = rig.floor.machineRecipeStateFor("slow")?.detached()
        assertTrue(batch.progressSeconds > 0f)

        rig.run(14f)
        assertEquals(batch, rig.floor.machineProductionStateFor("slow"))
        assertEquals(parts, rig.floor.machineRecipeStateFor("slow"))

        rig.runUntil { !rig.floor.isHalted("slow") }
        rig.run(5f)
        assertTrue(rig.floor.machineProductionStateFor("slow")?.productInstanceId != "batch-1")
        assertEquals(1, rig.floor.activeProducts.size)
    }

    @Test
    fun `a stopped gate inspects nothing, and then does`() {
        val gate = machine("gate", "camera-gate", 20, 4)
        val rig = Rig(floorOf(presses(2) + gate), chance = { chanceOracle(pick = { it - 1 }) { _, _ -> false } })
        rig.runUntil { rig.floor.isHalted("gate") }
        val inspected = rig.all<QaInspectionCompletedEvent>().size
        rig.run(14f)
        assertEquals(inspected, rig.all<QaInspectionCompletedEvent>().size)
        rig.runUntil(limitSeconds = 20f) { rig.all<QaInspectionCompletedEvent>().size > inspected }
    }

    @Test
    fun `a machine bought during an update keeps working`() {
        val rig = Rig(floorOf(presses(3)))
        rig.runUntil { rig.updates.isNotEmpty() }
        val before = rig.floor.placedObjects.map { it.id }.toSet()
        val bought = rig.floor.purchaseAndPlace(
            PlacedShopObjectKind.MACHINE, "auto-wheel-press", TileCoordinate(12, 6), profiles
        )
        assertTrue(bought is PurchaseResult.Success)
        val id = rig.floor.placedObjects.single { it.id !in before }.id
        while (rig.updates.isNotEmpty()) {
            rig.step()
            assertFalse(rig.floor.isHalted(id))
        }
        assertTrue(rig.all<ProductionStartedEvent>().count { it.second.machineId == id } > 20)
    }

    @Test
    fun `a sold machine leaves its group, and the others take their turns`() {
        val rig = Rig(floorOf(presses(6)))
        rig.runUntil { rig.updates.isNotEmpty() }
        val (now, next) = rig.updates.single().groups
        for (id in listOf(now.first(), next.first())) assertNotNull(rig.floor.sell(id, isShiftStarted = true))

        assertEquals(listOf(now.drop(1), next.drop(1)), rig.updates.single().groups.take(2))
        rig.run(50f)
        assertEquals(5, rig.all<MachineUpdateStartedEvent>().size, "the one sold while it stood had its event")
        assertEquals(4, rig.all<MachineUpdateEndedEvent>().size)
        assertTrue(rig.updates.isEmpty())
    }

    @Test
    fun `a machine that breaks stays in its group, and its repair does not end the update`() {
        val rig = Rig(floorOf(presses(1)))
        rig.runUntil { rig.updates.isNotEmpty() }
        rig.floor.state.updateMachine("auto-0") { it.isBroken = true }
        assertTrue(rig.floor.repair("auto-0"))
        rig.run(6f)
        assertEquals(false, (rig.floor.findObjectById("auto-0") as PlacedShopObject.Machine).isBroken)
        assertTrue(rig.floor.isHalted("auto-0"))
        assertNotNull(rig.floor.updateSecondsLeft("auto-0"))
        rig.run(10f)
        assertFalse(rig.floor.isHalted("auto-0"))
        assertNull(rig.floor.updateSecondsLeft("auto-0"))
    }

    // --- people and the machine ---

    private fun walker(id: String = "rider", x: Int = 7) = PlacedShopObject.Worker(
        id, RIDER, TileCoordinate(x, 4), workerRole = WorkerRole.VISITOR, isSpawned = true,
        movementPath = (5..8).map { TileCoordinate(x, it) }
    )

    private fun rideRig(catalogId: String, updateAt: Float, vararg walkers: PlacedShopObject) = Rig(
        floorOf(machine("servo", catalogId, 10, 5), *walkers),
        waves = listOf(update(updateAt)),
        belts = listOf(belt("in", 5, 9), belt("out", 11, 29)),
        chance = { chanceOracle { kind, _ -> kind == ChanceKind.BELT_CARRY } }
    )

    private fun Rig.position(id: String) = floor.findObjectById(id)?.position

    @Test
    fun `a machine that updates lets nobody in, and they step off in front of it`() {
        val rig = rideRig("servo-station", updateAt = 0.5f, walker())
        rig.runUntil { rig.all<WorkerLeftBeltEvent>().isNotEmpty() }
        assertEquals(TileCoordinate(9, 5), rig.position("rider"))
        rig.run(5f)
        assertTrue(rig.floor.isHalted("servo") && rig.all<WorkerEnteredMachineEvent>().isEmpty())
    }

    @Test
    fun `whoever is inside when the update starts waits there until it ends`() {
        val rig = rideRig(SLOW, updateAt = 4f, walker())
        rig.runUntil { rig.floor.snapshot().machinePasses.isNotEmpty() }
        rig.runUntil(4f) { rig.updates.isNotEmpty() }
        val pass = rig.floor.snapshot().machinePasses.single()

        rig.run(14f)
        assertEquals(pass, rig.floor.snapshot().machinePasses.single())

        rig.runUntil(20f) { rig.position("rider") != null }
        assertTrue(rig.updates.isEmpty())
    }

    @Test
    fun `whoever waits for a taken machine gives up when it starts to update`() {
        val rig = rideRig(SLOW, updateAt = 6f, walker("first", 8), walker("second", 6))
        rig.runUntil(6f) { rig.updates.isNotEmpty() }
        assertEquals("first", rig.floor.snapshot().machinePasses.single().worker.id)
        assertEquals(TileCoordinate(9, 5), rig.position("second"))

        rig.runUntil(1f) { rig.position("second")?.y != 5 || rig.all<WorkerLeftBeltEvent>().size == 2 }
        assertEquals(listOf("first"), rig.all<WorkerEnteredMachineEvent>().map { it.second.objectId })
    }

    @Test
    fun `a machine that is sold or breaks during its update lets go of whoever is in it`() {
        for (isSold in listOf(true, false)) {
            val rig = rideRig(SLOW, updateAt = 4f, walker())
            rig.runUntil { rig.updates.isNotEmpty() }
            assertEquals(1, rig.floor.snapshot().machinePasses.size)
            if (isSold) assertNotNull(rig.floor.sell("servo", isShiftStarted = true))
            else rig.floor.state.updateMachine("servo") { it.isBroken = true }
            rig.step()
            assertEquals(1, rig.all<WorkerLeftMachineEvent>().size)
            assertNotNull(rig.position("rider"))
            rig.run(20f)
            assertTrue(rig.updates.isEmpty())
        }
    }

    // --- saves ---

    @Test
    fun `a save at any time of an update reloads as it was and goes on the same way`() {
        val rig = Rig(floorOf(automatic + others))
        rig.run(0.5f)
        val saved = mutableListOf<Pair<Float, ShopFloorSnapshot>>()
        while (rig.seconds < 47f) {
            rig.run(3f)
            saved += rig.seconds to rig.floor.snapshot()
        }
        assertEquals(setOf(0, 1, 2), saved.flatMap { it.second.machineUpdates }.map { it.groupIndex }.toSet())

        for ((at, snapshot) in saved) {
            val json = FaultoryJson.instance.encodeToString(ShopFloorSnapshot.serializer(), snapshot)
            val loaded = Rig(
                FaultoryJson.instance.decodeFromString(ShopFloorSnapshot.serializer(), json), elapsedSeconds = at
            )
            assertEquals(persisted(snapshot), persisted(loaded.floor.snapshot()))

            loaded.run(50f)
            assertTrue(loaded.updates.isEmpty())
            val rest = rig.all<MachineUpdateStartedEvent>().filter { it.first > at }.map { it.second }
            assertEquals(rest, loaded.all<MachineUpdateStartedEvent>().map { it.second })
        }
    }

    private fun persisted(snapshot: ShopFloorSnapshot) =
        snapshot.copy(workerAnimationStates = emptyMap(), workerReplanStates = emptyMap())

    private companion object {
        const val STEP = 0.05f
        const val RIDER = "rider"
        const val SLOW = "slow-servo"
    }
}
