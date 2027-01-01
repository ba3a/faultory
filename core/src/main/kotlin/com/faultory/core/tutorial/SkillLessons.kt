package com.faultory.core.tutorial

import com.faultory.core.content.FixtureProfile
import com.faultory.core.content.MachineType
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.AutoAssignSkippedEvent
import com.faultory.core.encounters.CostumePutOnEvent
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.MachineRepairStartedEvent
import com.faultory.core.encounters.ObjectPlacedEvent
import com.faultory.core.encounters.ObjectUpgradedEvent
import com.faultory.core.encounters.ProductionStartedEvent
import com.faultory.core.encounters.WorkerAssignedEvent
import com.faultory.core.encounters.WorkerAssignmentKind
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.PlacedShopObjectKind

/** Which skills an event on the floor shows the player to have. */
internal class SkillLessons(
    private val world: HintWorld,
    private val ui: HintUiState
) {
    /**
     * The parts that the level's combining machines need. Only this level's: springs made before
     * the servo level teach nothing about feeding a servo station.
     */
    private val combinedParts: Set<String> = world.offers
        .mapNotNull { world.machinesById[it.catalogId]?.recipe }
        .flatMap { recipe -> recipe.inputs.map { it.productId } }
        .toSet()

    fun taughtBy(event: GameEvent): List<HintSkill> = when (event) {
        is ObjectPlacedEvent -> taughtByPlacing(event)
        is WorkerAssignedEvent -> taughtByAssigning(event)
        is AutoAssignSkippedEvent -> listOf(HintSkill.USE_AUTO_ASSIGN)
        is ObjectUpgradedEvent -> listOf(HintSkill.UPGRADE_UNIT)
        is CostumePutOnEvent -> listOf(HintSkill.WEAR_COSTUME)
        is MachineRepairStartedEvent -> listOf(HintSkill.REPAIR_MACHINE)
        is ProductionStartedEvent -> listOfNotNull(HintSkill.FEED_SERVO.takeIf { event.productId in combinedParts })
        else -> emptyList()
    }

    private fun taughtByPlacing(event: ObjectPlacedEvent): List<HintSkill> = buildList {
        add(HintSkill.PLACE_CARD)
        when (event.kind) {
            PlacedShopObjectKind.WORKER -> {
                add(HintSkill.HIRE_WORKER)
                if (world.workersById[event.catalogId]?.profileFor(WorkerRole.SECURITY) != null) {
                    add(HintSkill.HIRE_GUARD)
                }
            }

            PlacedShopObjectKind.MACHINE -> {
                val machine = world.machinesById[event.catalogId]
                when (machine?.type) {
                    MachineType.PRODUCER -> add(HintSkill.PLACE_PRODUCER)
                    MachineType.QA -> add(HintSkill.ADD_QA)
                    MachineType.FIXTURE ->
                        if (machine.fixtureProfile is FixtureProfile.CardboardBox) add(HintSkill.PLACE_BOX)
                    MachineType.SECURITY_CAMERA, null -> Unit
                }
            }
        }
    }

    private fun taughtByAssigning(event: WorkerAssignedEvent): List<HintSkill> = buildList {
        if (event.assignment == WorkerAssignmentKind.QA_POST) add(HintSkill.ADD_QA)
        val machine = event.machineId?.let(world.shopFloor::findObjectById) as? PlacedShopObject.Machine
        if (world.machinesById[machine?.catalogId]?.type == MachineType.SECURITY_CAMERA) {
            add(HintSkill.STAFF_CAMERA)
        }
        if (event.isAutomatic) {
            add(HintSkill.USE_AUTO_ASSIGN)
        } else {
            add(HintSkill.ASSIGN_WORKER)
            if (ui.draggedWorkerId == event.objectId) add(HintSkill.ASSIGN_BY_DRAG)
        }
    }
}
