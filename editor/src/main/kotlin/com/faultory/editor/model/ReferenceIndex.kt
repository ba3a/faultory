package com.faultory.editor.model

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.WaveContent
import com.faultory.core.encounters.EncounterEffect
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
            is AssetSelection.Visitor -> referencesToVisitor(target.id)
            is AssetSelection.Level -> referencesToLevel(target.id)
            is AssetSelection.Blueprint -> referencesToBlueprint(target.shopAssetPath)
            is AssetSelection.Scenery -> SceneryReferences(document).referencesTo(target.kind, target.id)
            is AssetSelection.MapElement -> referencesToMapElement(target.kind, target.id)
            is AssetSelection.Encounter ->
                conditionReferences(ConditionIdKind.ENCOUNTER, target.id) + firingReferences(target.id)
            is AssetSelection.NamedCondition -> conditionReferences(ConditionIdKind.CONDITION, target.id)
            is AssetSelection.Interaction -> conditionReferences(ConditionIdKind.INTERACTION, target.id)
            is AssetSelection.InterfaceTexts, AssetSelection.InterfaceTheme, is AssetSelection.Hint,
            is AssetSelection.Costume,
            AssetSelection.InteractionsRoot, AssetSelection.Sounds, AssetSelection.Effects,
            AssetSelection.TutorialRoot, AssetSelection.MapRoot -> emptyList()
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
        return out + conditionReferences(ConditionIdKind.PRODUCT, productId)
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
        document.visitorCatalog.visitors.filter { it.workerId == workerId }.forEach { visitor ->
            out += Reference(
                source = AssetSelection.Visitor(visitor.id),
                field = "workerId",
                description = "Visitor '${visitor.id}' has this worker's profile",
            )
        }
        return out + conditionReferences(ConditionIdKind.WORKER, workerId)
    }

    private fun referencesToVisitor(visitorId: String): List<Reference> =
        document.levelCatalog.levels.flatMap { waveReferences(it, visitorId) } +
            conditionReferences(ConditionIdKind.VISITOR, visitorId)

    private fun waveReferences(level: LevelDefinition, visitorId: String): List<Reference> =
        level.waves.flatMapIndexed { waveIndex, wave ->
            when (val content = wave.content) {
                is WaveContent.Visitors -> content.groups.mapIndexedNotNull { index, group ->
                    if (group.kindId != visitorId) return@mapIndexedNotNull null
                    Reference(
                        source = AssetSelection.Level(level.id),
                        field = "waves[$waveIndex].content.groups[$index].kindId",
                        description = "Wave '${wave.id}' of level '${level.id}' brings this visitor",
                    )
                }
                is WaveContent.MachineUpdate -> emptyList()
            }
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
        return out + conditionReferences(ConditionIdKind.MACHINE, machineId)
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
        return out + hintReferences(levelId) + conditionReferences(ConditionIdKind.LEVEL, levelId) +
            MapReferences(document.factoryMap).toLevel(levelId)
    }

    private fun hintReferences(levelId: String): List<Reference> =
        document.hintCatalog.hints.flatMap { hint ->
            hint.levels.mapIndexedNotNull { index, id ->
                if (id != levelId) return@mapIndexedNotNull null
                Reference(
                    source = AssetSelection.Hint(hint.id),
                    field = "levels[$index]",
                    description = "Hint '${hint.id}' shows on this level",
                )
            }
        }

    private fun referencesToMapElement(kind: MapElementKind, id: String): List<Reference> {
        val onMap = when (kind) {
            MapElementKind.ACTOR -> MapReferences(document.factoryMap).toActor(id)
            MapElementKind.MEETING -> MapReferences(document.factoryMap).toMeeting(id)
            else -> emptyList()
        }
        return onMap + kind.conditionKind()?.let { conditionReferences(it, id) }.orEmpty()
    }

    /** Deleting what these name leaves them as authored; validation reports conditions. */
    private fun conditionReferences(kind: ConditionIdKind, id: String): List<Reference> =
        document.conditions()
            .filter { it.condition.names(kind, id) }
            .map { Reference(it.owner, it.field, "A condition of ${it.field} names this ${kind.label}") } +
            document.encountersWriting(kind, id).map {
                Reference(AssetSelection.Encounter(it), "effect.counterKey", "A counter key names this ${kind.label}")
            }

    private fun firingReferences(encounterId: String): List<Reference> =
        document.encounterCatalog.encounters
            .filter { it.effect == EncounterEffect.FireEvent(encounterId) }
            .map {
                Reference(AssetSelection.Encounter(it.id), "effect.eventId", "Encounter '${it.id}' fires this one")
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
