package com.faultory.core.shop

import com.faultory.core.TestAssets
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.LevelWave
import com.faultory.core.content.RecipeInput
import com.faultory.core.content.VisitorBehaviour
import com.faultory.core.content.VisitorDefinition
import com.faultory.core.content.VisitorGroup
import com.faultory.core.content.WaveContent
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.CashFlowReason
import com.faultory.core.encounters.CashSpentEvent
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.MachineBrokenEvent
import com.faultory.core.encounters.MachineRepairStartedEvent
import com.faultory.core.encounters.MachineRepairedEvent
import com.faultory.core.encounters.ProductHandedOverEvent
import com.faultory.core.encounters.ProductPickedUpEvent
import com.faultory.core.encounters.ProductionCancelledEvent
import com.faultory.core.encounters.ProductionStartedEvent
import com.faultory.core.encounters.QaInspectionStartedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.VisitorReachedTargetEvent
import com.faultory.core.encounters.WorkerTakenEvent
import com.faultory.core.encounters.WorkerTipsyEvent
import com.faultory.core.shop.systems.ChanceKind
import com.faultory.core.shop.systems.ChanceOracle
import com.faultory.core.shop.systems.WaveSchedule
import com.faultory.core.shop.systems.chanceOracle
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What protesters break, what a broken machine still does, and how it gets repaired. */
class ShopFloorProtesterTest {
    private val shopCatalog = FileSystemContentSource(TestAssets.root).load().shopCatalog
    private val profiles = shopCatalog.workers.associateBy { it.id }

    /** Every product takes longer than a test. The coiler is operated by hand and needs a gear. */
    private val machinesById = shopCatalog.machines
        .map { it.copy(recipe = it.recipe?.copy(durationSeconds = 1000f)) }
        .map {
            if (it.id != "spring-coiler") it
            else it.copy(recipe = it.recipe?.copy(inputs = listOf(RecipeInput("gear", 1))))
        }
        .associateBy { it.id }

    private val definitions = listOf(
        VisitorDefinition(PROTESTER, "agent", 30f, VisitorBehaviour.BreakMachines()),
        VisitorDefinition(AGENT, "agent", 60f, VisitorBehaviour.TakeAway()),
        VisitorDefinition(CAT, "cat", 60f, VisitorBehaviour.SitAround()),
        VisitorDefinition(FRIEND, "party-friend", 60f, VisitorBehaviour.HandOut())
    ).associateBy { it.id }

    /** [visitors] of [kind] come in at once at the door in the west. */
    private inner class Rig(
        placements: List<PlacedShopObject> = emptyList(),
        visitors: Int = 1,
        kind: String = PROTESTER,
        belts: List<ConveyorBelt> = emptyList(),
        cash: Int = 500,
        snapshot: ShopFloorSnapshot = ShopFloorSnapshot(placements = placements, cash = cash),
        chance: ChanceOracle = chanceOracle { _, _ -> false }
    ) {
        val log = mutableListOf<Pair<Float, GameEvent>>()
        var seconds = 0f
        val floor = ShopFloor(
            blueprint = ShopBlueprint(
                id = "protest-test",
                qualityThresholdPercent = 65f,
                shiftLengthSeconds = 300f,
                floor = TileRect(0, 0, 30, 12),
                conveyorBelts = belts,
                doors = listOf(ShopDoor("west", door, Orientation.WEST)),
                floorTuning = FloorTuning()
            ),
            machineSpecsById = machinesById,
            snapshot = snapshot,
            waveSchedule = WaveSchedule(
                if (visitors == 0) emptyList() else {
                    val group = VisitorGroup(kind, visitors, "west")
                    listOf(LevelWave("wave", 0f, 0f, WaveContent.Visitors(listOf(group))))
                },
                definitions
            ),
            random = Random(1),
            chanceOracle = chance,
            events = ShopFloorEvents { "test" }.apply { observe { log += seconds to it } },
            availableUpgradeIds = listOf("auto-wheel-press")
        )

        val visitors get() = floor.snapshot().visitors.visitors
        val broken get() = all<MachineBrokenEvent>()

        fun worker(id: String) = floor.findObjectById(id) as PlacedShopObject.Worker

        fun machine(id: String) = floor.findObjectById(id) as PlacedShopObject.Machine

        fun run(duration: Float) = repeat((duration / STEP).toInt()) { step() }

        fun step() {
            seconds += STEP
            floor.update(STEP, profiles)
        }

        fun runUntil(limitSeconds: Float = 60f, isDone: () -> Boolean) {
            val end = seconds + limitSeconds
            do step() while (!isDone() && seconds < end)
            assertTrue(isDone(), "not within $limitSeconds s: ${floor.snapshot()}")
        }

        fun runUntilRepaired(machineId: String) {
            assertTrue(floor.repair(machineId))
            runUntil { !machine(machineId).isBroken }
        }

        inline fun <reified T : GameEvent> all(): List<Pair<Float, T>> =
            log.mapNotNull { (at, event) -> (event as? T)?.let { at to it } }
    }

    private fun machine(id: String, tile: TileCoordinate, catalogId: String = "wheel-press") =
        PlacedShopObject.Machine(id, catalogId, tile, Orientation.NORTH)

    private fun operatorOf(machine: PlacedShopObject.Machine) = PlacedShopObject.Worker(
        id = "operator",
        catalogId = "anywork-1",
        position = machine.position + Orientation.NORTH.step(),
        assignedMachineId = machine.id,
        assignedSlotIndex = 0,
        workerRole = WorkerRole.PRODUCER_OPERATOR
    )

    /** A floor where [machine] breaks in the first step: a protester is at its west side. */
    private fun aboutToBreak(machine: PlacedShopObject.Machine, vararg others: PlacedShopObject) =
        ShopFloorSnapshot(
            placements = listOf(machine, protester("protester", machine.position + Orientation.WEST.step())) + others,
            visitors = VisitorsSnapshot(visitors = listOf(attackOn(machine, "protester", 0.01f))),
            cash = 500
        )

    private fun protester(id: String, tile: TileCoordinate) =
        PlacedShopObject.Worker(id, "agent", tile, workerRole = WorkerRole.VISITOR, isSpawned = true)

    private fun attackOn(machine: PlacedShopObject.Machine, protesterId: String, breakSeconds: Float) = VisitorState(
        workerId = protesterId,
        kindId = PROTESTER,
        waveId = "wave",
        doorId = "west",
        phase = VisitorPhase.STAYING,
        targetObjectId = machine.id,
        remainingSeconds = 30f,
        protester = ProtesterState(breakSeconds)
    )

    // --- the protester ---

    @Test
    fun `a protester breaks the nearest machine in 4 s, then a second one, and leaves`() {
        val rig = Rig(
            listOf(
                machine("far", TileCoordinate(20, 4)),
                machine("near", TileCoordinate(4, 4), "security-camera"),
                machine("middle", TileCoordinate(9, 4), "snack-table")
            )
        )
        rig.runUntil { rig.visitors.single().phase == VisitorPhase.STAYING }
        val startedAt = rig.seconds
        assertTrue(rig.floor.isBreaking(rig.visitors.single().workerId))
        rig.runUntil { rig.broken.isNotEmpty() }
        assertEquals(4f, rig.seconds - startedAt, TOLERANCE)

        rig.runUntil { rig.visitors.isEmpty() }

        assertEquals(listOf("near", "middle"), rig.broken.map { it.second.machineId })
        assertEquals(2, rig.all<VisitorReachedTargetEvent>().size)
        assertFalse(rig.machine("far").isBroken)
        assertTrue(rig.seconds < 30f)
    }

    @Test
    fun `a protester leaves after 30 s, even from an attack`() {
        val target = machine("target", TileCoordinate(5, 5))
        val snapshot = aboutToBreak(target)
        val late = attackOn(target, "protester", 4f).copy(remainingSeconds = 2f)
        val rig = Rig(visitors = 0, snapshot = snapshot.copy(visitors = VisitorsSnapshot(visitors = listOf(late))))
        rig.runUntil { rig.visitors.single().phase == VisitorPhase.LEAVING }
        assertEquals(2f, rig.seconds, TOLERANCE)
        rig.runUntil { rig.visitors.isEmpty() }
        assertTrue(rig.broken.isEmpty())
    }

    @Test
    fun `protesters without a machine do not block the door, and leave after 30 s`() {
        val rig = Rig(visitors = 2)
        rig.run(10f)
        assertEquals(2, rig.visitors.size)
        assertTrue(rig.visitors.none { rig.worker(it.workerId).position == door })

        rig.runUntil { rig.visitors.any { it.phase == VisitorPhase.LEAVING } }
        assertEquals(30f, rig.seconds, 0.5f)
        rig.runUntil { rig.visitors.isEmpty() }
    }

    @Test
    fun `two protesters at one machine break it once, and it counts for one of them`() {
        val target = machine("target", TileCoordinate(5, 5))
        val second = protester("second", TileCoordinate(6, 5))
        val snapshot = aboutToBreak(target, second)
        val rig = Rig(
            visitors = 0,
            snapshot = snapshot.copy(
                visitors = VisitorsSnapshot(
                    visitors = listOf(attackOn(target, "protester", 0.01f), attackOn(target, "second", 0.01f))
                )
            )
        )
        rig.step()
        rig.step()

        assertEquals("protester", rig.broken.single().second.breakerObjectId)
        assertEquals(listOf(1, 0), rig.visitors.map { it.protester.brokenMachines })
        assertTrue(rig.visitors.all { it.phase == VisitorPhase.ARRIVING && it.targetObjectId == null })

        // A repaired machine is a machine like any other.
        rig.runUntilRepaired("target")
        rig.runUntil { rig.broken.size == 2 }
    }

    @Test
    fun `a protester whose machine is sold goes to the next one`() {
        val target = machine("target", TileCoordinate(5, 5))
        val next = machine("next", TileCoordinate(9, 5))
        val snapshot = aboutToBreak(target, next)
            .copy(visitors = VisitorsSnapshot(visitors = listOf(attackOn(target, "protester", 2f))))
        val rig = Rig(visitors = 0, snapshot = snapshot)
        rig.run(1f)
        assertNotNull(rig.floor.sell("target", isShiftStarted = true))

        rig.runUntil { rig.broken.isNotEmpty() }

        assertEquals("next", rig.broken.single().second.machineId)
        assertEquals(1, rig.visitors.single().protester.brokenMachines)
    }

    @Test
    fun `a protester on the way to a machine that somebody else breaks looks for another`() {
        val first = machine("first", TileCoordinate(9, 4))
        val rig = Rig(
            visitors = 1,
            snapshot = aboutToBreak(first, machine("other", TileCoordinate(20, 4))).copy(
                visitors = VisitorsSnapshot(visitors = listOf(attackOn(first, "protester", 2f)))
            )
        )
        rig.runUntil { rig.visitors.any { it.workerId != "protester" && it.targetObjectId == "first" } }
        rig.runUntil { rig.broken.isNotEmpty() }
        rig.runUntil(2f) { rig.visitors.any { it.workerId != "protester" && it.targetObjectId == "other" } }
    }

    // --- what comes out of a machine ---

    @Test
    fun `all that is in a machine goes to the floor, and only the unfinished batch is lost`() {
        val servo = machine("servo", TileCoordinate(5, 5), "servo-station").copy(faultyInventoryCount = 1)
        val rig = Rig(
            visitors = 0,
            snapshot = aboutToBreak(servo).copy(
                machineProductionStates = listOf(MachineProductionState("servo", "batch", "servo")),
                machineRecipeStates = listOf(
                    MachineRecipeState(
                        machineId = "servo",
                        inputBuffer = mutableMapOf("spring" to 2, "gear" to 1),
                        outputQueue = mutableListOf(QueuedMachineOutput("done", "servo")),
                        inputFaults = mutableMapOf("spring" to mutableListOf(ProductFaultReason.SABOTAGE))
                    )
                )
            )
        )
        rig.step()

        assertEquals("batch", rig.all<ProductionCancelledEvent>().single().second.productInstanceId)
        assertTrue(rig.floor.machineProductionStates.isEmpty() && rig.floor.machineRecipeStates.isEmpty())
        assertEquals(0, rig.machine("servo").faultyInventoryCount)
        assertTrue(rig.floor.activeProducts.all { it.state == ShopProductState.ON_FLOOR })
        assertEquals(
            listOf(
                "gear" to null,
                "servo" to null,
                "servo" to ProductFaultReason.PRODUCTION_DEFECT,
                "spring" to null,
                "spring" to ProductFaultReason.SABOTAGE
            ),
            rig.floor.activeProducts.map { it.productId to it.faultReason }
                .sortedWith(compareBy({ it.first }, { it.second?.name.orEmpty() }))
        )
        assertEquals(5, rig.floor.activeProducts.map { it.tile }.distinct().size)
    }

    @Test
    fun `a running inspection ends and its product returns to the belt`() {
        val belt = ConveyorBelt("belt", listOf(TileCoordinate(1, 8), TileCoordinate(29, 8)))
        val gate = machine("gate", TileCoordinate(10, 7), "camera-gate")
        val product = ShopProduct("p", "wheel", "press", state = ShopProductState.CARRIED, holderObjectId = "gate")
        val snapshot = aboutToBreak(gate).copy(
            products = listOf(product),
            qaInspectionStates = listOf(QaInspectionState("gate", "p", TileCoordinate(10, 8)))
        )
        val rig = Rig(visitors = 0, belts = listOf(belt), snapshot = snapshot)
        rig.step()

        assertTrue(rig.floor.qaInspectionStates.isEmpty())
        val returned = rig.floor.activeProducts.single()
        assertEquals(ShopProductState.ON_BELT, returned.state)
        assertNull(returned.holderObjectId)
        assertTrue(returned.inspectedByObjectIds.isEmpty())
        rig.run(3f)
        assertTrue(rig.all<QaInspectionStartedEvent>().isEmpty())
    }

    // --- a broken machine and its operator ---

    @Test
    fun `a broken machine stands in the way and makes nothing, and its operator works on after the repair`() {
        val press = machine("press", TileCoordinate(5, 5))
        val rig = Rig(visitors = 0, snapshot = aboutToBreak(press, operatorOf(press)))
        rig.step()
        rig.run(10f)

        assertTrue(rig.floor.isHalted("press") && rig.floor.isOccupied(press.position))
        assertTrue(rig.all<ProductionStartedEvent>().isEmpty())
        assertEquals("press", rig.worker("operator").assignedMachineId)
        assertEquals(TileCoordinate(5, 6), rig.worker("operator").position)

        rig.runUntilRepaired("press")
        assertEquals(1, rig.all<ProductionStartedEvent>().size)
    }

    @Test
    fun `a broken machine takes no part from the belt`() {
        val servo = machine("servo", TileCoordinate(5, 5), "servo-station").copy(isBroken = true)
        val belt = ConveyorBelt("belt", listOf(TileCoordinate(1, 5), TileCoordinate(4, 5)))
        val part = ShopProduct("gear", "gear", "mill", state = ShopProductState.ON_BELT, tile = TileCoordinate(4, 5))
        val rig = Rig(
            visitors = 0,
            belts = listOf(belt),
            snapshot = ShopFloorSnapshot(placements = listOf(servo), products = listOf(part), cash = 500)
        )
        rig.run(3f)
        assertEquals("gear", rig.floor.activeProducts.single().id)

        rig.runUntilRepaired("servo")
        rig.step()
        assertTrue(rig.floor.activeProducts.isEmpty())
    }

    @Test
    fun `the operator of a broken machine fetches no parts`() {
        val coiler = machine("coiler", TileCoordinate(5, 5), "spring-coiler").copy(isBroken = true)
        val part = ShopProduct("gear", "gear", "mill", state = ShopProductState.ON_FLOOR, tile = TileCoordinate(9, 6))
        val rig = Rig(
            visitors = 0,
            snapshot = ShopFloorSnapshot(listOf(coiler, operatorOf(coiler)), listOf(part), cash = 500)
        )
        rig.run(5f)
        assertEquals(TileCoordinate(5, 6), rig.worker("operator").position)
        assertTrue(rig.all<ProductPickedUpEvent>().isEmpty())

        rig.runUntilRepaired("coiler")
        rig.runUntil { rig.all<ProductPickedUpEvent>().isNotEmpty() }
        rig.runUntil { rig.all<ProductionStartedEvent>().isNotEmpty() }
    }

    @Test
    fun `an operator who brings a part waits with it until the repair`() {
        val coiler = machine("coiler", TileCoordinate(5, 5), "spring-coiler")
        val part = ShopProduct(
            "gear", "gear", "mill", state = ShopProductState.CARRIED,
            carrierWorkerId = "operator", holderObjectId = "operator", reworkTargetMachineId = "coiler"
        )
        val carrying = operatorOf(coiler).copy(position = TileCoordinate(9, 6), carriedProductId = "gear")
        val rig = Rig(
            visitors = 0, snapshot = aboutToBreak(coiler, carrying).copy(products = listOf(part))
        )
        rig.run(8f)
        assertEquals("gear", rig.worker("operator").carriedProductId)
        assertEquals(TileCoordinate(5, 6), rig.worker("operator").position)

        rig.runUntilRepaired("coiler")
        rig.runUntil { rig.all<ProductionStartedEvent>().isNotEmpty() }
    }

    @Test
    fun `a machine breaks while its operator is taken, and they work at it after the repair`() {
        val press = machine("press", TileCoordinate(5, 5))
        val away = AbsentWorker(operatorOf(press), remainingSeconds = 5f)
        val outputs = (1..6).map { QueuedMachineOutput("done-$it", "wheel") }
        val rig = Rig(
            visitors = 0,
            snapshot = aboutToBreak(press).copy(
                absentWorkers = listOf(away),
                machineRecipeStates = listOf(MachineRecipeState("press", outputQueue = outputs.toMutableList()))
            )
        )
        rig.step()
        assertEquals(6, rig.floor.activeProducts.size)
        // A product there would keep the operator from the job for good.
        assertTrue(rig.floor.activeProducts.none { it.tile == TileCoordinate(5, 6) })

        rig.runUntil { rig.floor.findObjectById("operator") != null }
        rig.runUntil { rig.worker("operator").position == TileCoordinate(5, 6) }
        assertTrue(rig.all<ProductionStartedEvent>().isEmpty())
        rig.runUntilRepaired("press")
        rig.runUntil { rig.all<ProductionStartedEvent>().isNotEmpty() }
    }

    @Test
    fun `a machine breaks while a cleaner gives its operator a product, and nothing is lost`() {
        val belt = ConveyorBelt("belt", listOf(TileCoordinate(1, 9), TileCoordinate(5, 9)))
        val press = machine("press", TileCoordinate(5, 5))
        val cleaner = PlacedShopObject.Worker(
            "cleaner", "cleaner-basic", TileCoordinate(6, 6),
            carriedProductId = "p", workerRole = WorkerRole.CLEANER, isSpawned = true
        )
        val carried = ShopProduct(
            "p", "wheel", "press", state = ShopProductState.CARRIED,
            carrierWorkerId = "cleaner", holderObjectId = "cleaner"
        )
        val snapshot = aboutToBreak(press, operatorOf(press), cleaner).copy(
            products = listOf(carried),
            visitors = VisitorsSnapshot(visitors = listOf(attackOn(press, "protester", 0.2f)))
        )
        val rig = Rig(visitors = 0, belts = listOf(belt), snapshot = snapshot)
        rig.step()
        assertNotNull(rig.floor.workerAnimationState("operator").interaction)
        rig.runUntil { rig.broken.isNotEmpty() }
        rig.runUntil { rig.all<ProductHandedOverEvent>().isNotEmpty() }

        rig.runUntil { rig.worker("operator").carriedProductId == null }
        assertEquals("p", rig.floor.activeProducts.single().id)
        rig.runUntil { rig.worker("operator").position == TileCoordinate(5, 6) }
    }

    @Test
    fun `quality control gives a faulty product to no operator of a broken machine`() {
        val belt = ConveyorBelt("belt", listOf(TileCoordinate(1, 8), TileCoordinate(29, 8)))
        val press = machine("press", TileCoordinate(5, 4)).copy(isBroken = true)
        val inspector = PlacedShopObject.Worker(
            "inspector", "target-inspector", TileCoordinate(10, 7),
            workerRole = WorkerRole.QA, qaPostTile = TileCoordinate(10, 7), orientation = Orientation.NORTH,
            carriedProductId = "p"
        )
        val faulty = ShopProduct(
            "p", "wheel", "press", ProductFaultReason.PRODUCTION_DEFECT, ShopProductState.CARRIED,
            carrierWorkerId = "inspector", holderObjectId = "inspector"
        )
        val verdict = QaInspectionState(
            "inspector", "p", TileCoordinate(10, 8), isComplete = true, classifiedAsFaulty = true
        )
        val rig = Rig(
            visitors = 0, belts = listOf(belt),
            snapshot = ShopFloorSnapshot(
                listOf(press, operatorOf(press), inspector), listOf(faulty),
                qaInspectionStates = listOf(verdict), cash = 500
            )
        )
        rig.run(3f)
        assertTrue(rig.all<ProductHandedOverEvent>().isEmpty())

        rig.runUntilRepaired("press")
        rig.runUntil { rig.all<ProductHandedOverEvent>().isNotEmpty() }
    }

    @Test
    fun `auto-assign skips a broken machine, and the player may still send somebody there`() {
        val press = machine("press", TileCoordinate(5, 5)).copy(isBroken = true)
        val idle = PlacedShopObject.Worker("idle", "anywork-1", TileCoordinate(9, 9))
        val rig = Rig(listOf(press, idle), visitors = 0)

        assertEquals(0, rig.floor.autoAssign(profiles))
        assertIs<WorkerAssignmentResult.Success>(rig.floor.assignWorkerToMachine("idle", "press", profiles))
    }

    @Test
    fun `a guard at a broken camera sees nobody and stays there`() {
        val press = machine("press", TileCoordinate(20, 5))
        fun rig(isBroken: Boolean): Rig {
            val camera = machine("camera", TileCoordinate(5, 5), "security-camera").copy(isBroken = isBroken)
            val guard = PlacedShopObject.Worker(
                "guard", "shop-guard", TileCoordinate(5, 4),
                assignedMachineId = "camera", assignedSlotIndex = 0, workerRole = WorkerRole.SECURITY
            )
            return Rig(
                listOf(camera, guard, press, operatorOf(press)), visitors = 0,
                chance = chanceOracle { kind, _ -> kind == ChanceKind.SABOTAGE }
            )
        }
        val working = rig(isBroken = false)
        working.runUntil { working.worker("guard").pursuitTargetWorkerId == "operator" }

        val broken = rig(isBroken = true)
        broken.run(10f)
        assertEquals(TileCoordinate(5, 4), broken.worker("guard").position)
        assertNull(broken.worker("guard").pursuitTargetWorkerId)
    }

    // --- other visitors and broken counter items ---

    @Test
    fun `a broken barrel leaks no more`() {
        val barrel = machine("barrel", TileCoordinate(5, 5), "leaky-barrel")
        val rig = Rig(visitors = 0, snapshot = aboutToBreak(barrel))
        rig.step()
        assertTrue(rig.floor.wetTiles.isNotEmpty())
        rig.run(7f)
        assertTrue(rig.floor.wetTiles.isEmpty())
        rig.runUntilRepaired("barrel")
        rig.step()
        assertTrue(rig.floor.wetTiles.isNotEmpty())
    }

    @Test
    fun `a broken coffee machine sobers nobody up`() {
        fun tipsyAfterSixSeconds(isBroken: Boolean): Boolean {
            val coffee = machine("coffee", TileCoordinate(5, 5), "coffee-machine").copy(isBroken = isBroken)
            val worker = PlacedShopObject.Worker("worker", "target-intern", TileCoordinate(6, 6))
            val rig = Rig(
                visitors = 0,
                snapshot = ShopFloorSnapshot(
                    listOf(coffee, worker), tipsyWorkers = listOf(TipsyWorker("worker", FRIEND, 20f))
                )
            )
            rig.run(6f)
            return rig.floor.isTipsy("worker")
        }
        assertFalse(tipsyAfterSixSeconds(isBroken = false))
        assertTrue(tipsyAfterSixSeconds(isBroken = true))
    }

    @Test
    fun `a friend leaves a snack table that breaks, and comes to none that is broken`() {
        val table = machine("table", TileCoordinate(5, 5), "snack-table")
        val atTable = attackOn(table, "friend", 0f).copy(kindId = FRIEND)
        val friend = protester("friend", TileCoordinate(5, 4)).copy(catalogId = "party-friend")
        val breaking = aboutToBreak(table, friend)
        val rig = Rig(
            visitors = 0,
            snapshot = breaking.copy(visitors = VisitorsSnapshot(visitors = breaking.visitors.visitors + atTable))
        )
        rig.step()
        rig.step()
        assertEquals(VisitorPhase.LEAVING, rig.visitors.single { it.workerId == "friend" }.phase)

        val late = Rig(listOf(table.copy(isBroken = true)), kind = FRIEND)
        late.run(10f)
        assertTrue(late.all<VisitorReachedTargetEvent>().isEmpty() && late.all<WorkerTipsyEvent>().isEmpty())
    }

    @Test
    fun `a friend on the way to a snack table that breaks gives it up`() {
        val table = machine("table", TileCoordinate(9, 4), "snack-table")
        val snapshot = aboutToBreak(table)
            .copy(visitors = VisitorsSnapshot(visitors = listOf(attackOn(table, "protester", 2f))))
        val rig = Rig(kind = FRIEND, snapshot = snapshot)
        rig.runUntil { rig.visitors.any { it.kindId == FRIEND && it.targetObjectId == "table" } }
        rig.runUntil { rig.broken.isNotEmpty() }
        rig.step()
        assertNull(rig.visitors.single { it.kindId == FRIEND }.targetObjectId)
    }

    @Test
    fun `a cat gets up from a machine or a box that breaks, and sits on none that is broken`() {
        for (catalogId in listOf("wheel-press", "cardboard-box")) {
            val seat = machine("seat", TileCoordinate(5, 5), catalogId)
            val cat = protester("cat", TileCoordinate(5, 4)).copy(catalogId = "cat")
            val sitting = attackOn(seat, "cat", 0f).copy(kindId = CAT, sittingSeconds = 15f)
            val breaking = aboutToBreak(seat, cat)
            val rig = Rig(
                visitors = 0,
                snapshot = breaking.copy(visitors = VisitorsSnapshot(visitors = breaking.visitors.visitors + sitting))
            )
            rig.step()
            rig.run(10f)
            assertFalse(rig.floor.isSitting("cat"), catalogId)
            assertNull(rig.floor.seatOf("cat"), catalogId)

            val late = Rig(listOf(seat.copy(isBroken = true)), kind = CAT)
            late.run(15f)
            assertTrue(late.floor.sittingCatIds.isEmpty(), catalogId)
        }
    }

    @Test
    fun `a broken desk holds no agent and does not protect its guard`() {
        val desk = machine("desk", TileCoordinate(5, 5), "paperwork-desk")
        val guard = PlacedShopObject.Worker(
            "guard", "shop-guard", TileCoordinate(5, 4),
            assignedMachineId = "desk", assignedSlotIndex = 0, workerRole = WorkerRole.SECURITY
        )
        val rig = Rig(listOf(desk.copy(isBroken = true), guard), kind = AGENT)
        rig.runUntil { rig.all<WorkerTakenEvent>().isNotEmpty() }
        assertTrue(rig.all<VisitorReachedTargetEvent>().isEmpty())

        // An agent who fills in forms there lets go of the desk once it breaks.
        val agent = protester("agent", TileCoordinate(6, 5))
        val forms = attackOn(desk, "agent", 0f)
            .copy(kindId = AGENT, agent = AgentState(AgentErrand.FORMS, errandSeconds = 15f))
        val breaking = aboutToBreak(desk, guard, agent)
        val held = Rig(
            visitors = 0,
            snapshot = breaking.copy(visitors = VisitorsSnapshot(visitors = breaking.visitors.visitors + forms))
        )
        held.runUntil(5f) { held.all<WorkerTakenEvent>().isNotEmpty() }
    }

    @Test
    fun `an agent checks no papers of a broken machine`() {
        val press = machine("press", TileCoordinate(6, 5)).copy(isBroken = true)
        val rig = Rig(
            listOf(press, operatorOf(press)), kind = AGENT,
            chance = chanceOracle { kind, _ -> kind == ChanceKind.PAPER_CHECK }
        )
        rig.runUntil { rig.all<WorkerTakenEvent>().isNotEmpty() }
        assertTrue(rig.all<VisitorReachedTargetEvent>().isEmpty())
    }

    // --- repair, sale and the other commands ---

    @Test
    fun `a repair takes 30 percent of the price at once and lasts 5 s`() {
        val rig = Rig(
            listOf(
                machine("press", TileCoordinate(5, 5)).copy(isBroken = true),
                machine("auto", TileCoordinate(9, 5), "auto-wheel-press").copy(isBroken = true),
                machine("whole", TileCoordinate(13, 5))
            ),
            visitors = 0,
            cash = 47
        )
        assertEquals(18, rig.floor.repairQuote("press"))
        assertEquals(46, rig.floor.repairQuote("auto"), "30% of 154, rounded down")
        assertNull(rig.floor.repairQuote("whole"))
        assertFalse(rig.floor.repair("whole"))

        assertTrue(rig.floor.repair("press"))
        assertEquals(29, rig.floor.cash)
        assertEquals(-18, rig.all<MachineRepairStartedEvent>().single().second.cashChange)
        assertEquals(CashFlowReason.REPAIR, rig.all<CashSpentEvent>().single().second.reason)
        assertNull(rig.floor.repairQuote("press"))
        assertFalse(rig.floor.repair("press"), "one repair at a time")

        val before = rig.floor.snapshot()
        assertFalse(rig.floor.repair("auto"), "cash is short")
        assertEquals(before, rig.floor.snapshot())

        rig.runUntil { rig.all<MachineRepairedEvent>().isNotEmpty() }
        assertEquals(5f, rig.seconds, TOLERANCE)
        assertFalse(rig.floor.isHalted("press"))
        assertNull(rig.machine("press").repairSeconds)
    }

    @Test
    fun `a broken machine sells for nothing and is neither rotated nor upgraded, even during its repair`() {
        val press = machine("press", TileCoordinate(5, 5)).copy(isBroken = true, investedCash = 60)
        val rig = Rig(listOf(press), visitors = 0)
        repeat(2) {
            for (isShiftStarted in listOf(false, true)) assertEquals(0, rig.floor.saleQuote("press", isShiftStarted))
            assertTrue(rig.floor.upgradeOptionsFor("press", profiles).isEmpty())
            assertFalse(rig.floor.tryUpgradeObject("press", "auto-wheel-press", 0))
            assertFalse(rig.floor.rotateMachine("press", Orientation.EAST))
            rig.floor.repair("press")
        }
        val cash = rig.floor.cash
        assertEquals(0, rig.floor.sell("press", isShiftStarted = true))
        assertEquals(cash, rig.floor.cash)
        rig.run(6f)
        assertTrue(rig.all<MachineRepairedEvent>().isEmpty())
    }

    // --- saves ---

    @Test
    fun `a save during an attack or a repair continues`() {
        val press = machine("press", TileCoordinate(5, 5))
        val first = Rig(
            visitors = 0,
            snapshot = aboutToBreak(
                press, operatorOf(press),
                machine("repaired", TileCoordinate(15, 5)).copy(isBroken = true, repairSeconds = 3f)
            ).copy(visitors = VisitorsSnapshot(visitors = listOf(attackOn(press, "protester", 2f))))
        )
        first.run(1f)
        val saved = first.floor.snapshot()
        val json = FaultoryJson.instance
        val loaded = json.decodeFromString(
            ShopFloorSnapshot.serializer(), json.encodeToString(ShopFloorSnapshot.serializer(), saved)
        )
        assertEquals(saved, loaded)
        assertEquals(1f, loaded.visitors.visitors.single().protester.breakSeconds, TOLERANCE)

        val second = Rig(visitors = 0, snapshot = loaded)
        assertEquals(saved, second.floor.snapshot())
        for (rig in listOf(first, second)) rig.run(3f)
        assertEquals("press", second.broken.single().second.machineId)
        assertEquals("repaired", second.all<MachineRepairedEvent>().single().second.machineId)
        assertEquals(first.floor.snapshot(), second.floor.snapshot())
    }

    private companion object {
        const val PROTESTER = "protester"
        const val AGENT = "agent"
        const val CAT = "cat"
        const val FRIEND = "friend"
        const val STEP = 0.05f
        const val TOLERANCE = 0.11f
        val door = TileCoordinate(0, 4)
    }
}
