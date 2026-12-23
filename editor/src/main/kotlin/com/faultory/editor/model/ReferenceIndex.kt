package com.faultory.editor.model

import com.faultory.core.content.LevelDefinition
import com.faultory.editor.ui.tree.AssetSelection

data class Reference(
    val source: AssetSelection,
    val field: String,
    val description: String,
)

class ReferenceIndex(private val document: EditorDocument) {

    fun findReferencesTo(target: AssetSelection): List<Reference> {
        return when (target) {
            is AssetSelection.Product -> referencesToProduct(target.id)
            is AssetSelection.Worker -> referencesToWorker(target.id)
            is AssetSelection.Machine -> referencesToMachine(target.id)
            is AssetSelection.Level -> referencesToLevel(target.id)
            is AssetSelection.Blueprint -> referencesToBlueprint(target.shopAssetPath)
            is AssetSelection.Scenery -> SceneryReferences(document).referencesTo(target.kind, target.id)
            is AssetSelection.MapElement -> referencesToMapElement(target.kind, target.id)
            AssetSelection.MapRoot -> emptyList()
        }
    }

    private fun referencesToProduct(productId: String): List<Reference> {
        val out = mutableListOf<Reference>()
        document.shopCatalog.machines.forEach { machine ->
            machine.productIds.forEachIndexed { index, id ->
                if (id == productId) {
                    out += Reference(
                        source = AssetSelection.Machine(machine.id),
                        field = "productIds[$index]",
                        description = "Machine '${machine.id}' lists product in productIds",
                    )
                }
            }
            if (machine.recipe?.outputProductId == productId) {
                out += Reference(
                    source = AssetSelection.Machine(machine.id),
                    field = "recipe.outputProductId",
                    description = "Machine '${machine.id}' produces this product",
                )
            }
            machine.recipe?.inputs?.forEachIndexed { index, input ->
                if (input.productId == productId) {
                    out += Reference(
                        source = AssetSelection.Machine(machine.id),
                        field = "recipe.inputs[$index].productId",
                        description = "Machine '${machine.id}' consumes this product in its recipe",
                    )
                }
            }
        }
        document.shopCatalog.workers.forEach { worker ->
            worker.roleProfiles.forEachIndexed { rpIndex, profile ->
                profile.acceptedProductIds.forEachIndexed { index, id ->
                    if (id == productId) {
                        out += Reference(
                            source = AssetSelection.Worker(worker.id),
                            field = "roleProfiles[$rpIndex].acceptedProductIds[$index]",
                            description = "Worker '${worker.id}' role ${profile.role} accepts this product",
                        )
                    }
                }
            }
        }
        document.levelCatalog.levels.forEach { level ->
            level.targetProductIds.forEachIndexed { index, id ->
                if (id == productId) {
                    out += Reference(
                        source = AssetSelection.Level(level.id),
                        field = "targetProductIds[$index]",
                        description = "Level '${level.id}' counts this product for stars",
                    )
                }
            }
        }
        return out
    }

    private fun referencesToWorker(workerId: String): List<Reference> {
        val out = mutableListOf<Reference>()
        document.shopCatalog.machines.forEach { machine ->
            machine.minimumOperatorWorkerIds.forEachIndexed { index, id ->
                if (id == workerId) {
                    out += Reference(
                        source = AssetSelection.Machine(machine.id),
                        field = "minimumOperatorWorkerIds[$index]",
                        description = "Machine '${machine.id}' requires this worker as minimum operator",
                    )
                }
            }
        }
        document.levelCatalog.levels.forEach { level ->
            level.availableWorkerIds.forEachIndexed { index, id ->
                if (id == workerId) {
                    out += Reference(
                        source = AssetSelection.Level(level.id),
                        field = "availableWorkerIds[$index]",
                        description = "Level '${level.id}' makes this worker available",
                    )
                }
            }
            out += upgradeListReferences(level, workerId)
        }
        document.shopCatalog.workers.forEach { worker ->
            val tree = worker.upgradeTree ?: return@forEach
            if (tree.leftUpgradeId == workerId) {
                out += Reference(
                    source = AssetSelection.Worker(worker.id),
                    field = "upgradeTree.leftUpgradeId",
                    description = "Worker '${worker.id}' upgrades into this worker (left)",
                )
            }
            if (tree.rightUpgradeId == workerId) {
                out += Reference(
                    source = AssetSelection.Worker(worker.id),
                    field = "upgradeTree.rightUpgradeId",
                    description = "Worker '${worker.id}' upgrades into this worker (right)",
                )
            }
        }
        return out
    }

    private fun referencesToMachine(machineId: String): List<Reference> {
        val out = mutableListOf<Reference>()
        document.levelCatalog.levels.forEach { level ->
            level.availableMachineIds.forEachIndexed { index, id ->
                if (id == machineId) {
                    out += Reference(
                        source = AssetSelection.Level(level.id),
                        field = "availableMachineIds[$index]",
                        description = "Level '${level.id}' makes this machine available",
                    )
                }
            }
            out += upgradeListReferences(level, machineId)
        }
        document.shopCatalog.machines.forEach { machine ->
            val tree = machine.upgradeTree ?: return@forEach
            if (tree.leftUpgradeId == machineId) {
                out += Reference(
                    source = AssetSelection.Machine(machine.id),
                    field = "upgradeTree.leftUpgradeId",
                    description = "Machine '${machine.id}' upgrades into this machine (left)",
                )
            }
            if (tree.rightUpgradeId == machineId) {
                out += Reference(
                    source = AssetSelection.Machine(machine.id),
                    field = "upgradeTree.rightUpgradeId",
                    description = "Machine '${machine.id}' upgrades into this machine (right)",
                )
            }
        }
        document.blueprints.forEach { (path, blueprint) ->
            blueprint.machineSlots.forEachIndexed { index, slot ->
                if (slot.installedMachineId == machineId) {
                    out += Reference(
                        source = AssetSelection.Blueprint(path),
                        field = "machineSlots[$index].installedMachineId",
                        description = "Blueprint '${blueprint.id}' installs this machine in slot '${slot.id}'",
                    )
                }
            }
        }
        return out
    }

    private fun upgradeListReferences(level: LevelDefinition, targetId: String): List<Reference> =
        level.availableUpgradeIds.mapIndexedNotNull { index, id ->
            if (id != targetId) return@mapIndexedNotNull null
            Reference(
                source = AssetSelection.Level(level.id),
                field = "availableUpgradeIds[$index]",
                description = "Level '${level.id}' allows upgrades to it",
            )
        }

    private fun referencesToLevel(levelId: String): List<Reference> {
        val out = mutableListOf<Reference>()
        document.levelCatalog.levels.forEach { level ->
            if (level.recommendedNextLevelId == levelId) {
                out += Reference(
                    source = AssetSelection.Level(level.id),
                    field = "recommendedNextLevelId",
                    description = "Level '${level.id}' recommends this level as next",
                )
            }
            level.supplyingLevelIds.forEachIndexed { index, id ->
                if (id == levelId) {
                    out += Reference(
                        source = AssetSelection.Level(level.id),
                        field = "supplyingLevelIds[$index]",
                        description = "Level '${level.id}' receives supply from this level",
                    )
                }
            }
        }
        return out + conditionReferences(levelId) + MapReferences(document.factoryMap).toLevel(levelId)
    }

    private fun referencesToMapElement(kind: MapElementKind, id: String): List<Reference> = when (kind) {
        MapElementKind.ACTOR -> MapReferences(document.factoryMap).toActor(id)
        MapElementKind.MEETING -> MapReferences(document.factoryMap).toMeeting(id)
        else -> emptyList()
    }

    /** Deleting a level leaves these conditions as authored; validation then reports them. */
    private fun conditionReferences(levelId: String): List<Reference> {
        val levels = document.levelCatalog.levels.flatMap { level ->
            listOf(
                Triple(AssetSelection.Level(level.id), "unlockCondition", level.unlockCondition),
                Triple(AssetSelection.Level(level.id), "cleanerSpawnCondition", level.cleanerSpawnCondition),
            )
        }
        val workers = document.shopCatalog.workers.map {
            Triple(AssetSelection.Worker(it.id), "unlockCondition", it.unlockCondition)
        }
        val machines = document.shopCatalog.machines.flatMap { machine ->
            listOfNotNull(
                Triple(AssetSelection.Machine(machine.id), "unlockCondition", machine.unlockCondition),
                machine.recipe?.let {
                    Triple(AssetSelection.Machine(machine.id), "recipe.unlockCondition", it.unlockCondition)
                },
            )
        }
        val stages = document.factoryMap.stages().map { Triple(it.owner, it.field, it.stage.condition) }
        return (levels + workers + machines + stages)
            .filter { (_, _, condition) -> levelId in condition.levelIds() }
            .map { (source, field, _) -> Reference(source, field, "A condition of $field names this level") }
    }

    private fun referencesToBlueprint(shopAssetPath: String): List<Reference> {
        val out = mutableListOf<Reference>()
        document.levelCatalog.levels.forEach { level ->
            if (level.shopAssetPath == shopAssetPath) {
                out += Reference(
                    source = AssetSelection.Level(level.id),
                    field = "shopAssetPath",
                    description = "Level '${level.id}' uses this blueprint",
                )
            }
        }
        return out
    }
}
