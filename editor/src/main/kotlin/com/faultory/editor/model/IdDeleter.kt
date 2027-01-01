package com.faultory.editor.model

import com.faultory.core.content.BinaryUpgradeTree
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.WorkerProfile
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.EncounterEffect
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.graphics.InteractionIds
import com.faultory.core.i18n.CatalogMessageKey.COSTUME_DISPLAYNAME
import com.faultory.core.i18n.CatalogMessageKey.HINT_TEXT
import com.faultory.core.i18n.CatalogMessageKey.MAP_TEXT
import com.faultory.editor.ui.tree.AssetSelection

sealed class DeleteResult {
    object Success : DeleteResult()
    data class NotFound(val message: String) : DeleteResult()

    /** The delete would break another asset, so nothing was changed. */
    data class Refused(val message: String) : DeleteResult()
}

class IdDeleter(private val document: EditorDocument) {

    fun delete(selection: AssetSelection): DocumentEdit<DeleteResult> {
        return when (selection) {
            is AssetSelection.ShopCatalogEntry -> deleteShopEntry(selection)
            is AssetSelection.Visitor -> deleteVisitor(selection.id)
            is AssetSelection.Level -> deleteLevel(selection.id)
            is AssetSelection.Blueprint -> deleteBlueprint(selection.shopAssetPath)
            is AssetSelection.Scenery -> deleteScenery(selection.kind, selection.id)
            is AssetSelection.MapElement -> deleteMapElement(selection.kind, selection.id)
            is AssetSelection.Encounter -> deleteEncounter(selection.id)
            is AssetSelection.NamedCondition -> deleteNamedCondition(selection.id)
            is AssetSelection.Hint -> deleteHint(selection.id)
            is AssetSelection.Interaction -> deleteInteraction(selection.id)
            AssetSelection.InteractionsRoot, AssetSelection.TutorialRoot, AssetSelection.MapRoot,
            is AssetSelection.InterfaceTexts, AssetSelection.InterfaceTheme, AssetSelection.Sounds,
            AssetSelection.Effects ->
                refused(DeleteResult.Refused("The ${selection.typeName} cannot be deleted"))
        }
    }

    private fun deleteShopEntry(
        selection: AssetSelection.ShopCatalogEntry,
    ): DocumentEdit<DeleteResult> = when (selection) {
        is AssetSelection.Product -> deleteProduct(selection.id)
        is AssetSelection.Worker -> deleteWorker(selection.id)
        is AssetSelection.Machine -> deleteMachine(selection.id)
        is AssetSelection.Costume -> deleteCostume(selection.id)
    }

    private fun refused(result: DeleteResult) = DocumentEdit(result, document)

    private fun deleted(next: EditorDocument) = DocumentEdit<DeleteResult>(DeleteResult.Success, next)

    private fun deleteScenery(kind: SceneryKind, id: String): DocumentEdit<DeleteResult> {
        if (!kind.collection.contains(document, id)) {
            val label = kind.label.replaceFirstChar(Char::uppercase)
            return refused(DeleteResult.NotFound("$label '$id' not found"))
        }
        return deleted(SceneryReferences(kind.collection.remove(document, id)).delete(kind, id))
    }

    private fun deleteMapElement(kind: MapElementKind, id: String): DocumentEdit<DeleteResult> {
        if (!kind.collection.contains(document, id)) {
            val label = kind.label.replaceFirstChar(Char::uppercase)
            return refused(DeleteResult.NotFound("$label '$id' not found"))
        }
        val removed = kind.collection.remove(document, id)
        val references = MapReferences(removed.factoryMap)
        val cascaded = when (kind) {
            MapElementKind.ACTOR -> removed.copy(factoryMap = references.deleteActor(id))
            MapElementKind.MEETING -> removed.copy(factoryMap = references.deleteMeeting(id))
            else -> removed
        }
        return deleted(cascaded.withoutUnusedMapTexts(document))
    }

    /**
     * What named the encounter keeps behaving as if it never triggered: its conditions no longer
     * hold, and an effect that fired it only marks its own encounter.
     */
    private fun deleteEncounter(id: String): DocumentEdit<DeleteResult> {
        if (!EncounterCollection.contains(document, id)) {
            return refused(DeleteResult.NotFound("Encounter '$id' not found"))
        }
        return deleted(
            EncounterCollection.remove(document, id)
                .rewriteFiredEncounters { if (it.eventId == id) EncounterEffect.MarkTriggered else it }
                .rewriteConditions { condition ->
                    condition.rewriteLeaves { if (it == Condition.EncounterTriggered(id)) Condition.Never else it }
                }
        )
    }

    /** Each reference to the condition takes its body, so that everything behaves as before. */
    private fun deleteNamedCondition(id: String): DocumentEdit<DeleteResult> {
        val body = NamedConditionCollection.find(document, id)?.body
            ?: return refused(DeleteResult.NotFound("Named condition '$id' not found"))
        return deleted(
            NamedConditionCollection.remove(document, id).rewriteConditions { condition ->
                condition.rewriteLeaves { if (it == Condition.Ref(id)) body else it }
            }
        )
    }

    /** Its waves stay without it; validation reports one that then brings nobody. */
    private fun deleteVisitor(id: String): DocumentEdit<DeleteResult> {
        if (!VisitorCollection.contains(document, id)) {
            return refused(DeleteResult.NotFound("Visitor '$id' not found"))
        }
        return deleted(VisitorCollection.remove(document, id).withWaveVisitor(id, null))
    }

    /** Nothing names a costume but the workers of a saved shift, whom the game then treats as undressed. */
    private fun deleteCostume(id: String): DocumentEdit<DeleteResult> {
        if (!CostumeCollection.contains(document, id)) {
            return refused(DeleteResult.NotFound("Costume '$id' not found"))
        }
        val removed = CostumeCollection.remove(document, id)
        return deleted(removed.copy(translations = removed.translations.deleteId(COSTUME_DISPLAYNAME.category, id)))
    }

    private fun deleteHint(id: String): DocumentEdit<DeleteResult> {
        if (!HintCollection.contains(document, id)) {
            return refused(DeleteResult.NotFound("Hint '$id' not found"))
        }
        val removed = HintCollection.remove(document, id)
        return deleted(removed.copy(translations = removed.translations.deleteId(HINT_TEXT.category, id)))
    }

    /** Conditions that count the interaction stay as authored; validation reports them. */
    private fun deleteInteraction(id: String): DocumentEdit<DeleteResult> {
        if (id == InteractionIds.HAND_OFF) {
            return refused(DeleteResult.Refused("Code asks for interaction '$id' by name; it cannot be deleted"))
        }
        if (!InteractionCollection.contains(document, id)) {
            return refused(DeleteResult.NotFound("Interaction '$id' not found"))
        }
        return deleted(InteractionCollection.remove(document, id))
    }

    /** Drops the translations of the texts that only the deleted elements showed. */
    private fun EditorDocument.withoutUnusedMapTexts(before: EditorDocument): EditorDocument {
        fun textIds(map: FactoryMap) =
            (map.routes.map { it.textId } + map.props.map { it.textId }).filterNotNull().toSet()
        val unused = textIds(before.factoryMap) - textIds(factoryMap)
        return copy(translations = unused.fold(translations) { texts, id -> texts.deleteId(MAP_TEXT.category, id) })
    }

    private fun deleteProduct(id: String): DocumentEdit<DeleteResult> {
        val catalog = document.shopCatalog
        val original = catalog.products.firstOrNull { it.id == id }
            ?: return refused(DeleteResult.NotFound("Product '$id' not found"))
        val producers = catalog.machines.filter { it.recipe?.outputProductId == id }
        if (producers.isNotEmpty()) {
            val names = producers.joinToString { "'${it.id}'" }
            return refused(
                DeleteResult.Refused(
                    "Product '$id' is the recipe output of $names. " +
                        "Change the recipe or delete the machine first."
                )
            )
        }
        val products = catalog.products.toMutableList().also { it.remove(original) }
        val machines = catalog.machines.map { stripProductFromMachine(it, id) }
        val workers = catalog.workers.map { stripProductFromWorker(it, id) }
        val levels = document.levelCatalog.levels.map { level ->
            level.copy(targetProductIds = level.targetProductIds.filterNot { it == id })
        }
        return deleted(
            document.copy(
                shopCatalog = catalog.copy(products = products, machines = machines, workers = workers),
                levelCatalog = document.levelCatalog.copy(levels = levels),
                translations = document.translations.deleteId("products", id),
            )
        )
    }

    private fun deleteWorker(id: String): DocumentEdit<DeleteResult> {
        val catalog = document.shopCatalog
        val original = catalog.workers.firstOrNull { it.id == id }
            ?: return refused(DeleteResult.NotFound("Worker '$id' not found"))
        val visitors = document.visitorCatalog.visitors.filter { it.workerId == id }
        if (visitors.isNotEmpty()) {
            val names = visitors.joinToString { "'${it.id}'" }
            val message = "Worker '$id' is the profile of visitor $names. Change or delete the visitor first."
            return refused(DeleteResult.Refused(message))
        }
        val workers = catalog.workers.toMutableList().also { it.remove(original) }
            .map { stripWorkerFromWorker(it, id) }
        val machines = catalog.machines.map { stripWorkerFromMachine(it, id) }
        val levels = document.levelCatalog.levels.map { stripWorkerFromLevel(it, id) }
        return deleted(
            document.copy(
                shopCatalog = catalog.copy(workers = workers, machines = machines),
                levelCatalog = document.levelCatalog.copy(levels = levels),
                translations = document.translations.deleteId("workers", id),
            )
        )
    }

    private fun deleteMachine(id: String): DocumentEdit<DeleteResult> {
        val catalog = document.shopCatalog
        val original = catalog.machines.firstOrNull { it.id == id }
            ?: return refused(DeleteResult.NotFound("Machine '$id' not found"))
        val machines = catalog.machines.toMutableList().also { it.remove(original) }
            .map { stripMachineFromMachine(it, id) }
        val levels = document.levelCatalog.levels.map { stripMachineFromLevel(it, id) }
        return deleted(
            document.copy(
                shopCatalog = catalog.copy(machines = machines),
                levelCatalog = document.levelCatalog.copy(levels = levels),
                translations = document.translations.deleteId("machines", id),
            )
        )
    }

    /** Conditions naming the level stay as authored; validation reports them. */
    private fun deleteLevel(id: String): DocumentEdit<DeleteResult> {
        val catalog = document.levelCatalog
        val original = catalog.levels.firstOrNull { it.id == id }
            ?: return refused(DeleteResult.NotFound("Level '$id' not found"))
        val levels = catalog.levels.toMutableList().also { it.remove(original) }
            .map { stripLevelFromLevel(it, id) }
        return deleted(
            document.copy(
                levelCatalog = catalog.copy(levels = levels),
                translations = document.translations.deleteId("levels", id),
                factoryMap = MapReferences(document.factoryMap).deleteLevel(id),
            ).withHintLevel(id, null)
        )
    }

    /** Blueprints have no translations of their own. */
    private fun deleteBlueprint(path: String): DocumentEdit<DeleteResult> {
        if (path !in document.blueprints) {
            return refused(DeleteResult.NotFound("Blueprint at '$path' not found"))
        }
        val levels = document.levelCatalog.levels.map { level ->
            if (level.shopAssetPath == path) level.copy(shopAssetPath = "") else level
        }
        return deleted(
            document.copy(
                blueprints = document.blueprints - path,
                levelCatalog = document.levelCatalog.copy(levels = levels),
            )
        )
    }

    private fun stripProductFromMachine(machine: MachineSpec, id: String): MachineSpec {
        val productIds = machine.productIds.filterNot { it == id }
        val recipe = machine.recipe?.let {
            val inputs = it.inputs.filterNot { input -> input.productId == id }
            if (inputs == it.inputs) it else it.copy(inputs = inputs)
        }
        return if (productIds == machine.productIds && recipe == machine.recipe) machine
        else machine.copy(productIds = productIds, recipe = recipe)
    }

    private fun stripProductFromWorker(worker: WorkerProfile, id: String): WorkerProfile {
        val updated = worker.roleProfiles.map { profile ->
            val rewritten = profile.acceptedProductIds.filterNot { it == id }
            if (rewritten == profile.acceptedProductIds) profile else profile.copy(acceptedProductIds = rewritten)
        }
        return if (updated == worker.roleProfiles) worker else worker.copy(roleProfiles = updated)
    }

    private fun stripWorkerFromWorker(worker: WorkerProfile, id: String): WorkerProfile {
        val tree = worker.upgradeTree?.let { stripFromTree(it, id) }
        return if (tree == worker.upgradeTree) worker else worker.copy(upgradeTree = tree)
    }

    private fun stripWorkerFromMachine(machine: MachineSpec, id: String): MachineSpec {
        val ids = machine.minimumOperatorWorkerIds.filterNot { it == id }
        return if (ids == machine.minimumOperatorWorkerIds) machine
        else machine.copy(minimumOperatorWorkerIds = ids)
    }

    private fun stripWorkerFromLevel(level: LevelDefinition, id: String): LevelDefinition {
        val ids = level.availableWorkerIds.filterNot { it == id }
        val upgrades = level.availableUpgradeIds.filterNot { it == id }
        return if (ids == level.availableWorkerIds && upgrades == level.availableUpgradeIds) level
        else level.copy(availableWorkerIds = ids, availableUpgradeIds = upgrades)
    }

    private fun stripMachineFromMachine(machine: MachineSpec, id: String): MachineSpec {
        val tree = machine.upgradeTree?.let { stripFromTree(it, id) }
        return if (tree == machine.upgradeTree) machine else machine.copy(upgradeTree = tree)
    }

    private fun stripMachineFromLevel(level: LevelDefinition, id: String): LevelDefinition {
        val ids = level.availableMachineIds.filterNot { it == id }
        val upgrades = level.availableUpgradeIds.filterNot { it == id }
        return if (ids == level.availableMachineIds && upgrades == level.availableUpgradeIds) level
        else level.copy(availableMachineIds = ids, availableUpgradeIds = upgrades)
    }

    private fun stripLevelFromLevel(level: LevelDefinition, id: String): LevelDefinition {
        val recommended = if (level.recommendedNextLevelId == id) null else level.recommendedNextLevelId
        val supplying = level.supplyingLevelIds.filterNot { it == id }
        return if (recommended == level.recommendedNextLevelId && supplying == level.supplyingLevelIds) level
        else level.copy(recommendedNextLevelId = recommended, supplyingLevelIds = supplying)
    }

    private fun stripFromTree(tree: BinaryUpgradeTree, id: String): BinaryUpgradeTree {
        val left = if (tree.leftUpgradeId == id) null else tree.leftUpgradeId
        val right = if (tree.rightUpgradeId == id) null else tree.rightUpgradeId
        return if (left == tree.leftUpgradeId && right == tree.rightUpgradeId) tree
        else tree.copy(leftUpgradeId = left, rightUpgradeId = right)
    }
}
