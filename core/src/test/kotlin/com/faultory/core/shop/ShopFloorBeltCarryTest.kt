package com.faultory.core.shop

import com.faultory.core.TestAssets
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.BinaryUpgradeTree
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.MachineSlotType
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.VisitorDefinition
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.content.WorkerRoleProfile
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.MachineBrokenEvent
import com.faultory.core.encounters.PursuitAbandonedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.VisitorEscortedEvent
import com.faultory.core.encounters.VisitorLeftEvent
import com.faultory.core.encounters.WorkerBoardedBeltEvent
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Whom a belt carries off, and what happens to them at its end, above all at a machine. */
class ShopFloorBeltCarryTest {
    private val shopCatalog = FileSystemContentSource(TestAssets.root).load().shopCatalog
    private val rider = WorkerProfile(
        RIDER, level = 1, hireCost = 0, walkSpeed = 160f, skin = "",
        listOf(WorkerRoleProfile(WorkerRole.VISITOR, taskDurationSeconds = 0f, beltTraversal = BeltTraversal.CARRIED))
    )
    private val profiles = (shopCatalog.workers + rider).associateBy { it.id }

    private val servoSpec = shopCatalog.machines.single { it.id == "servo-station" }
    private val machinesById = (
        shopCatalog.machines + listOf(
            servoSpec.copy(id = NO_OUTPUT, slots = servoSpec.slots.filter { it.type != MachineSlotType.BELT_OUTPUT }),
            servoSpec.copy(id = SLOW, recipe = servoSpec.recipe?.copy(durationSeconds = 20f)),
            servoSpec.copy(id = UPGRADABLE, upgradeTree = BinaryUpgradeTree(leftUpgradeId = "servo-station"))
        )
    ).associateBy(MachineSpec::id)

    private val definitions = listOf(
        VisitorDefinition(PROTESTER, RIDER, 60f, VisitorBehaviour.BreakMachines()),
        VisitorDefinition(FRIEND, RIDER, 60f, VisitorBehaviour.HandOut())
    ).associateBy { it.id }

    private val toMachine = ConveyorBelt("in", listOf(TileCoordinate(5, 5), TileCoordinate(9, 5)))
    private val fromMachine = ConveyorBelt("out", listOf(TileCoordinate(11, 5), TileCoordinate(29, 5)))

    private inner class Rig(
        val snapshot: ShopFloorSnapshot,
        belts: List<ConveyorBelt> = listOf(toMachine, fromMachine),
        seed: Int = 1,
        tuning: FloorTuning = FloorTuning(),
        chance: (Random) -> ChanceOracle = { chanceOracle { kind, _ -> kind == ChanceKind.BELT_CARRY } }
    ) {
        val log = mutableListOf<Pair<Float, GameEvent>>()
        var seconds = 0f
        private val random = Random(seed)
        val floor = ShopFloor(
            blueprint = ShopBlueprint(
                id = "carry-test",
                qualityThresholdPercent = 65f,
                shiftLengthSeconds = 300f,
                floor = TileRect(0, 0, 30, 12),
                conveyorBelts = belts,
                doors = listOf(ShopDoor("west", TileCoordinate(0, 1), Orientation.WEST)),
                floorTuning = tuning
            ),
            machineSpecsById = machinesById,
            snapshot = snapshot,
            waveSchedule = WaveSchedule(emptyList(), definitions),
            random = random,
            chanceOracle = chance(random),
            events = ShopFloorEvents { "test" }.apply { observe { log += seconds to it } },
            availableUpgradeIds = listOf("servo-station")
        )

        val passes get() = floor.snapshot().machinePasses
        val visitors get() = floor.snapshot().visitors.visitors

        fun worker(id: String) = floor.findObjectById(id) as? PlacedShopObject.Worker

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
    }

    private fun machine(id: String, x: Int, y: Int, catalogId: String = "servo-station") =
        PlacedShopObject.Machine(id, catalogId, TileCoordinate(x, y), Orientation.NORTH)

    private val servo = machine("servo", 10, 5)
    private val decoy = machine("decoy", 7, 9, "scrap-robot")

    /** Walks up from below the belt and steps onto it at ([x], 5). */
    private fun walker(id: String = "rider", x: Int = 7) = PlacedShopObject.Worker(
        id, RIDER, TileCoordinate(x, 4), workerRole = WorkerRole.VISITOR, isSpawned = true,
        movementPath = (5..8).map { TileCoordinate(x, it) }
    )

    private fun visit(id: String = "rider", kind: String = PROTESTER, remainingSeconds: Float = 60f) =
        VisitorState(id, kind, "wave", "west", target = TileCoordinate(7, 8), remainingSeconds = remainingSeconds)

    private fun floorWith(vararg units: PlacedShopObject, kind: String = PROTESTER) = ShopFloorSnapshot(
        placements = units.toList(),
        visitors = VisitorsSnapshot(
            visitors = units.filter { it.catalogId == RIDER }.map { visit(it.id, kind) }
        ),
        cash = 500
    )

    private fun part(id: String, productId: String, x: Int) =
        ShopProduct(id, productId, "test", state = ShopProductState.ON_BELT, tile = TileCoordinate(x, 5))

    // --- the belt ---

    @Test
    fun `a belt carries about half of those who step onto it, and a shipping end takes them out`() {
        val belt = ConveyorBelt("belt", listOf(TileCoordinate(3, 5), TileCoordinate(29, 5)))
        val carried = (1..SEEDS).count { seed ->
            val rig = Rig(floorWith(decoy, walker()), listOf(belt), seed, chance = ::RandomChanceOracle)
            rig.runUntil {
                rig.log.isNotEmpty() && (rig.all<MachineBrokenEvent>() + rig.all<VisitorLeftEvent>()).isNotEmpty()
            }
            val isCarried = rig.all<WorkerBoardedBeltEvent>().isNotEmpty()
            assertEquals(isCarried, rig.all<MachineBrokenEvent>().isEmpty(), "whoever is not carried walks across")
            if (isCarried) {
                assertEquals(TileCoordinate(29, 5), rig.all<VisitorLeftEvent>().single().second.tile)
                assertTrue(rig.visitors.isEmpty() && rig.worker("rider") == null)
            }
            isCarried
        }
        assertTrue(carried in SEEDS * 4 / 10..SEEDS * 6 / 10, "$carried of $SEEDS")
    }

    @Test
    fun `at an end without a machine they step off and go on`() {
        val rig = Rig(floorWith(decoy, walker()), listOf(toMachine))
        rig.runUntil { rig.all<WorkerLeftBeltEvent>().isNotEmpty() }
        assertEquals(TileCoordinate(9, 5), rig.worker("rider")?.position)

        rig.runUntil { rig.all<MachineBrokenEvent>().isNotEmpty() }
        assertEquals("decoy", rig.all<MachineBrokenEvent>().single().second.machineId, "a scrap robot breaks")
        assertEquals(1, rig.all<WorkerBoardedBeltEvent>().size, "only a step from the floor onto a belt counts")
        assertFalse(rig.worker("rider")!!.position in rig.floor.grid.beltTiles)
    }

    @Test
    fun `whoever is stuck behind products that do not move steps off`() {
        val queue = (7..9).map { part("spring-$it", "spring", it) }
        val rig = Rig(floorWith(decoy, walker(x = 5)).copy(products = queue), listOf(toMachine))
        rig.runUntil { rig.all<WorkerLeftBeltEvent>().isNotEmpty() }
        assertEquals(TileCoordinate(6, 5), rig.worker("rider")?.position)
        rig.runUntil { rig.all<MachineBrokenEvent>().isNotEmpty() }
    }

    @Test
    fun `other visitors are carried nowhere`() {
        val friend = walker().copy(catalogId = "party-friend")
        val cat = walker("cat", x = 6).copy(catalogId = "cat")
        val rig = Rig(floorWith(friend, cat), listOf(toMachine))
        rig.run(8f)
        assertTrue(rig.all<WorkerBoardedBeltEvent>().isEmpty())
    }

    // --- through the machine ---

    @Test
    fun `a pass holds the machine up for twice its working time, and nothing in it is lost`() {
        val passSeconds = (1..40).map { seed ->
            val rig = Rig(
                floorWith(servo, walker()).copy(
                    machineProductionStates =
                        listOf(MachineProductionState("servo", "batch-1", "servo", progressSeconds = 0f)),
                    machineRecipeStates = listOf(
                        MachineRecipeState("servo", inputBuffer = mutableMapOf("spring" to 1, "gear" to 1))
                    ),
                    products = listOf(part("queued-1", "gear", 5))
                ),
                seed = seed
            )
            rig.runUntil { rig.passes.isNotEmpty() }
            assertNull(rig.worker("rider"))
            assertTrue(rig.floor.isHalted("servo"))
            assertEquals(RunStaffing(workers = 0, automaticProducers = 1), rig.floor.staffing())
            val batch = rig.floor.machineProductionStateFor("servo")
            val stock = rig.floor.machineRecipeStateFor("servo")?.detached()
            val products = rig.floor.activeProducts.size
            rig.runUntil {
                val isInside = rig.passes.isNotEmpty()
                if (isInside) {
                    assertEquals(batch, rig.floor.machineProductionStateFor("servo"))
                    assertEquals(stock, rig.floor.machineRecipeStateFor("servo"))
                    assertEquals(products, rig.floor.activeProducts.size)
                }
                !isInside
            }
            assertFalse(rig.floor.isHalted("servo"))
            rig.all<WorkerLeftMachineEvent>().single().first - rig.all<WorkerEnteredMachineEvent>().single().first
        }
        assertTrue(passSeconds.all { it in 2.4f - STEP..3.6f + 2 * STEP }, "$passSeconds")
        assertTrue(passSeconds.max() - passSeconds.min() > 0.5f, "$passSeconds")
    }

    @Test
    fun `the batch and the parts behind it are all made after the pass`() {
        val stock = MachineRecipeState("servo", inputBuffer = mutableMapOf("spring" to 2, "gear" to 1))
        val rig = Rig(
            floorWith(servo, walker()).copy(
                machineProductionStates = listOf(MachineProductionState("servo", "batch-1", "servo")),
                machineRecipeStates = listOf(stock),
                products = listOf(part("queued-1", "gear", 5))
            )
        )
        rig.runUntil { rig.visitors.isEmpty() }
        rig.run(20f)
        assertEquals(3, rig.floor.consumeShipmentEvents().count { it.productId == "servo" })
        assertTrue(rig.floor.activeProducts.isEmpty() && rig.floor.machineRecipeStateFor("servo") == null)
    }

    @Test
    fun `they ride on along the output belt`() {
        val rig = Rig(floorWith(servo, walker()))
        rig.runUntil { rig.all<WorkerLeftMachineEvent>().isNotEmpty() }
        assertEquals(TileCoordinate(11, 5), rig.worker("rider")?.position)
        assertEquals(BeltRidePhase.RIDING, rig.floor.workerAnimationState("rider").beltRidePhase)

        rig.runUntil { rig.visitors.isEmpty() }
        assertEquals(TileCoordinate(29, 5), rig.all<VisitorLeftEvent>().single().second.tile)
    }

    @Test
    fun `they wait inside while the output tile is taken, but not for ever`() {
        val jam = (11..29).map { machine("jam-$it", it, 5, "cardboard-box") }
        fun rig(blocker: PlacedShopObject?) =
            Rig(floorWith(*listOfNotNull(servo, walker(), blocker).toTypedArray()))

        val rig = rig(jam.first())
        rig.runUntil { rig.passes.isNotEmpty() }
        rig.run(8f)
        assertTrue(rig.passes.single().remainingSeconds < 0f)
        assertNotNull(rig.floor.sell("jam-11", isShiftStarted = true))
        rig.step()
        assertEquals(TileCoordinate(11, 5), rig.worker("rider")?.position)

        val jammed = rig(jam.first())
        jammed.runUntil(20f) { jammed.all<WorkerLeftMachineEvent>().isNotEmpty() }
        assertFalse(jammed.worker("rider")!!.position in jammed.floor.grid.beltTiles)
    }

    @Test
    fun `without an output belt they step onto the nearest free tile and go on`() {
        val rig = Rig(floorWith(machine("servo", 10, 5, NO_OUTPUT), walker()), listOf(toMachine))
        rig.runUntil { rig.all<WorkerLeftMachineEvent>().isNotEmpty() }
        assertEquals(TileCoordinate(10, 4), rig.worker("rider")?.position)

        rig.runUntil { rig.all<MachineBrokenEvent>().isNotEmpty() }
        assertEquals("servo", rig.all<MachineBrokenEvent>().single().second.machineId)
    }

    @Test
    fun `two people never share a machine, and nobody gives up the wait`() {
        val snapshot = floorWith(machine("servo", 10, 5, SLOW), walker("first", 8), walker("second", 6))
            // Their time is up, so each is on the way out and would be taken off a tile they are stuck on.
            .copy(
                visitors = VisitorsSnapshot(
                    visitors = listOf("first", "second").map { visit(it, remainingSeconds = 1f) }
                )
            )
        val rig = Rig(snapshot)
        rig.runUntil(200f) {
            assertTrue(rig.passes.size <= 1)
            rig.visitors.isEmpty()
        }
        val entered = rig.all<WorkerEnteredMachineEvent>()
        val left = rig.all<WorkerLeftMachineEvent>()
        assertEquals(listOf("first", "second"), entered.map { it.second.objectId })
        assertEquals(listOf("first", "second"), left.map { it.second.objectId })
        assertTrue(entered[1].first >= left[0].first)
    }

    @Test
    fun `whoever waits behind a product or others gets into the machine in turn`() {
        val first = walker("first", 8)
        val second = walker("second", 6)
        val third = walker("third", 5)
        val spring = part("spring", "spring", 7)
        for ((riders, products) in listOf(
            listOf(first, second) to listOf(spring),
            listOf(first, second, third) to emptyList(),
            listOf(first, third, second) to emptyList()
        )) {
            val units = riders + machine("servo", 10, 5, SLOW)
            val rig = Rig(floorWith(*units.toTypedArray()).copy(products = products))
            rig.runUntil(200f) {
                assertTrue(rig.passes.size <= 1)
                rig.all<WorkerLeftMachineEvent>().size == riders.size
            }
            assertEquals(
                riders.map { it.id }.sorted(),
                rig.all<WorkerEnteredMachineEvent>().map { it.second.objectId },
                "stored as ${riders.map { it.id }}"
            )
        }
    }

    @Test
    fun `a machine that is broken, or breaks before they get there, lets nobody in`() {
        for (isBrokenFirst in listOf(true, false)) {
            val rig = Rig(floorWith(servo.copy(isBroken = isBrokenFirst), walker()))
            rig.runUntil { rig.worker("rider")?.position?.x == 8 }
            rig.floor.state.updateMachine("servo") { it.isBroken = true }
            rig.runUntil { rig.all<WorkerLeftBeltEvent>().isNotEmpty() }
            assertEquals(TileCoordinate(9, 5), rig.worker("rider")?.position)
            rig.run(3f)
            assertTrue(rig.all<WorkerEnteredMachineEvent>().isEmpty())
        }
    }

    @Test
    fun `a machine that is sold or breaks lets go of the person in it`() {
        for (isSold in listOf(true, false)) {
            val rig = Rig(floorWith(servo, walker()))
            rig.runUntil { rig.passes.isNotEmpty() }
            if (isSold) rig.floor.sell("servo", isShiftStarted = true)
            else rig.floor.state.updateMachine("servo") { it.isBroken = true }
            rig.step()
            assertEquals(TileCoordinate(9, 4), rig.worker("rider")?.position)
            assertTrue(rig.passes.isEmpty())
            rig.runUntil { rig.visitors.isEmpty() }
        }
    }

    @Test
    fun `a machine that is upgraded keeps the person until their time is up`() {
        val rig = Rig(floorWith(machine("servo", 10, 5, UPGRADABLE), walker()))
        rig.runUntil { rig.passes.isNotEmpty() }
        val before = rig.passes
        assertTrue(rig.floor.tryUpgradeObject("servo", "servo-station", 0))
        assertEquals(before, rig.passes)
        rig.run(before.single().remainingSeconds - 2 * STEP)
        assertTrue(rig.floor.isHalted("servo"))
        rig.runUntil(1f) { rig.worker("rider")?.position == TileCoordinate(11, 5) }
    }

    @Test
    fun `a machine that is turned keeps the person until their time is up`() {
        val otherBelt = ConveyorBelt("other", listOf(TileCoordinate(10, 11), TileCoordinate(10, 6)))
        val rig = Rig(floorWith(machine("servo", 10, 5, NO_OUTPUT), walker()), listOf(toMachine, otherBelt))
        rig.runUntil { rig.passes.isNotEmpty() }
        val before = rig.passes
        val turned = Orientation.entries.filter { it != Orientation.NORTH }
            .single { rig.floor.rotateMachine("servo", it) }
        assertEquals(turned, rig.floor.findObjectById("servo")?.orientation)
        assertEquals(before, rig.passes)
        rig.run(before.single().remainingSeconds - 2 * STEP)
        assertTrue(rig.floor.isHalted("servo"))
        rig.runUntil(1f) { rig.worker("rider") != null }
    }

    @Test
    fun `a guard gives up a friend who goes into a machine, and shows them out later`() {
        val guard = PlacedShopObject.Worker(
            "guard", "shop-guard", TileCoordinate(18, 9), workerRole = WorkerRole.SECURITY,
            pursuitTargetWorkerId = "rider"
        )
        val floor = floorWith(machine("servo", 10, 5, NO_OUTPUT), walker(x = 6), guard, kind = FRIEND)
        val rig = Rig(floor, listOf(toMachine))
        rig.runUntil { rig.passes.isNotEmpty() }
        assertNull(rig.worker("guard")?.pursuitTargetWorkerId)
        assertEquals(1, rig.all<PursuitAbandonedEvent>().size)

        rig.runUntil { rig.all<VisitorEscortedEvent>().isNotEmpty() }
        rig.runUntil { rig.visitors.isEmpty() }
    }

    @Test
    fun `everyone gets out even when every belt takes them`() {
        for (catalogId in listOf("servo-station", NO_OUTPUT)) {
            val rig = Rig(floorWith(machine("servo", 10, 5, catalogId), decoy, walker("first"), walker("second", 6)))
            rig.runUntil(200f) { rig.visitors.isEmpty() }
        }
    }

    // --- saves ---

    @Test
    fun `a save at any time of a ride or a pass reloads as it was, and the person still gets out`() {
        val rig = Rig(floorWith(servo, decoy, walker(), walker("second", 6)))
        val saved = mutableListOf<ShopFloorSnapshot>()
        rig.runUntil {
            val snapshot = rig.floor.snapshot()
            if (snapshot.beltRides.isNotEmpty() || snapshot.machinePasses.isNotEmpty()) saved += snapshot
            rig.visitors.isEmpty()
        }
        val savedPhases = saved.flatMap { it.beltRides }.map { it.phase }.toSet()
        assertEquals(BeltRidePhase.entries.toSet() - BeltRidePhase.EXITING, savedPhases)
        assertTrue(saved.any { it.machinePasses.isNotEmpty() })

        for (snapshot in saved.filterIndexed { index, _ -> index % 5 == 0 }) {
            val json = FaultoryJson.instance.encodeToString(ShopFloorSnapshot.serializer(), snapshot)
            val loaded = Rig(FaultoryJson.instance.decodeFromString(ShopFloorSnapshot.serializer(), json))
            assertEquals(persisted(snapshot), persisted(loaded.floor.snapshot()))

            loaded.runUntil { loaded.visitors.isEmpty() }
            assertTrue(loaded.passes.isEmpty())
            assertEquals(
                TileCoordinate(29, 5),
                loaded.all<VisitorLeftEvent>().first().second.tile,
                "whoever rode rides on"
            )
        }
    }

    @Test
    fun `nobody gets the id of someone in a machine`() {
        val inside = MachinePass(walker("worker-7"), "machine-9", 3f)
        val rig = Rig(ShopFloorSnapshot(machinePasses = listOf(inside)))
        assertEquals("worker-10", rig.floor.createObjectId(PlacedShopObjectKind.WORKER))
    }

    private fun persisted(snapshot: ShopFloorSnapshot) =
        snapshot.copy(workerAnimationStates = emptyMap(), workerReplanStates = emptyMap())

    private companion object {
        const val STEP = 0.05f
        const val SEEDS = 200
        const val RIDER = "rider"
        const val PROTESTER = "protester"
        const val FRIEND = "friend"
        const val NO_OUTPUT = "servo-without-output"
        const val SLOW = "slow-servo"
        const val UPGRADABLE = "upgradable-servo"
    }
}
