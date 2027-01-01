package com.faultory.editor.model

import com.faultory.core.content.BinaryUpgradeTree
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.ProductDefinition
import com.faultory.core.content.WorkerProfile
import com.faultory.core.graphics.InteractionIds
import com.faultory.core.i18n.CatalogMessageKey.COSTUME_DISPLAYNAME
import com.faultory.core.i18n.CatalogMessageKey.HINT_TEXT
import com.faultory.editor.repository.AssetPaths
import com.faultory.editor.ui.tree.AssetSelection

sealed class RenameResult {
    data class Success(val newSelection: AssetSelection) : RenameResult()
    data class Collision(val message: String) : RenameResult()
    data class NotFound(val message: String) : RenameResult()
    data class InvalidId(val message: String) : RenameResult()
}

class IdRenamer(private val document: EditorDocument) {

    fun rename(selection: AssetSelection, newId: String): DocumentEdit<RenameResult> {
        if (newId.isBlank()) return refused(RenameResult.InvalidId("New id must not be blank"))
        return renameSelected(selection, newId)
    }

    private fun renameSelected(selection: AssetSelection, newId: String): DocumentEdit<RenameResult> =
        when (selection) {
            is AssetSelection.ShopCatalogEntry -> renameShopEntry(selection, newId)
            is AssetSelection.Visitor -> renameVisitor(selection.id, newId)
            is AssetSelection.Level -> renameLevel(selection.id, newId)
            is AssetSelection.Blueprint -> renameBlueprint(selection.shopAssetPath, newId)
            is AssetSelection.Scenery -> renameScenery(selection.kind.collection, selection.id, newId)
            is AssetSelection.MapElement -> renameMapElement(selection.kind.collection, selection.id, newId)
            is AssetSelection.Encounter -> renameEncounter(selection.id, newId)
            is AssetSelection.NamedCondition -> renameNamedCondition(selection.id, newId)
            is AssetSelection.Hint -> renameHint(selection.id, newId)
            is AssetSelection.Interaction -> renameInteraction(selection.id, newId)
            AssetSelection.MapRoot, AssetSelection.TutorialRoot, AssetSelection.InteractionsRoot,
            is AssetSelection.InterfaceTexts, AssetSelection.InterfaceTheme, AssetSelection.Sounds,
            AssetSelection.Effects ->
                refused(RenameResult.InvalidId("Only an entry of a list has an id"))
        }

    private fun renameShopEntry(
        selection: AssetSelection.ShopCatalogEntry,
        newId: String,
    ): DocumentEdit<RenameResult> = when (selection) {
        is AssetSelection.Product -> renameProduct(selection.id, newId)
        is AssetSelection.Worker -> renameWorker(selection.id, newId)
        is AssetSelection.Machine -> renameMachine(selection.id, newId)
        is AssetSelection.Costume -> renameCostume(selection.id, newId)
    }

    private fun refused(result: RenameResult) = DocumentEdit(result, document)

    private fun renamed(selection: AssetSelection, next: EditorDocument = document) =
        DocumentEdit<RenameResult>(RenameResult.Success(selection), next)

    private fun <T : Any> renameScenery(
        collection: SceneryCollection<T>,
        oldId: String,
        newId: String,
    ): DocumentEdit<RenameResult> {
        val selection = AssetSelection.Scenery(collection.kind, newId)
        if (oldId == newId) return renamed(selection)
        val label = collection.kind.label.replaceFirstChar(Char::uppercase)
        val original = collection.find(document, oldId)
            ?: return refused(RenameResult.NotFound("$label '$oldId' not found"))
        if (collection.contains(document, newId)) {
            return refused(RenameResult.Collision("$label id '$newId' already exists"))
        }
        val replaced = collection.replace(document, oldId, collection.withId(original, newId))
        return renamed(selection, SceneryReferences(replaced).rename(collection.kind, oldId, newId))
    }

    private fun <T : Any> renameMapElement(
        collection: MapCollection<T>,
        oldId: String,
        newId: String,
    ): DocumentEdit<RenameResult> {
        val selection = collection.selectionOf(newId)
        if (oldId == newId) return renamed(selection)
        val label = collection.kind.label.replaceFirstChar(Char::uppercase)
        val original = collection.find(document, oldId)
            ?: return refused(RenameResult.NotFound("$label '$oldId' not found"))
        if (collection.contains(document, newId)) {
            return refused(RenameResult.Collision("$label id '$newId' already exists"))
        }
        val replaced = collection.replace(document, oldId, collection.withId(original, newId))
        val references = MapReferences(replaced.factoryMap)
        val next = when (collection.kind) {
            MapElementKind.ACTOR -> replaced.copy(factoryMap = references.renameActor(oldId, newId))
            MapElementKind.MEETING -> replaced.copy(factoryMap = references.renameMeeting(oldId, newId))
            else -> replaced
        }
        val kind = collection.kind.conditionKind() ?: return renamed(selection, next)
        return renamed(selection, next.renameInPlot(kind, oldId, newId))
    }

    /** Renames an encounter, the conditions that wait for it and the effects that fire it. */
    private fun renameEncounter(oldId: String, newId: String): DocumentEdit<RenameResult> =
        renameEntry(EncounterCollection, oldId, newId) { next ->
            next.rewriteFiredEncounters { if (it.eventId == oldId) it.copy(eventId = newId) else it }
                .rewriteConditions { it.renameId(ConditionIdKind.ENCOUNTER, oldId, newId) }
        }

    private fun renameNamedCondition(oldId: String, newId: String): DocumentEdit<RenameResult> =
        renameEntry(NamedConditionCollection, oldId, newId) { next ->
            next.renameInPlot(ConditionIdKind.CONDITION, oldId, newId)
        }

    private fun renameVisitor(oldId: String, newId: String): DocumentEdit<RenameResult> =
        renameEntry(VisitorCollection, oldId, newId) { next ->
            next.withWaveVisitor(oldId, newId).renameInPlot(ConditionIdKind.VISITOR, oldId, newId)
        }

    private fun renameCostume(oldId: String, newId: String): DocumentEdit<RenameResult> =
        renameEntry(CostumeCollection, oldId, newId) { next ->
            next.copy(translations = next.translations.renameId(COSTUME_DISPLAYNAME.category, oldId, newId))
        }

    private fun renameHint(oldId: String, newId: String): DocumentEdit<RenameResult> =
        renameEntry(HintCollection, oldId, newId) { next ->
            next.copy(translations = next.translations.renameId(HINT_TEXT.category, oldId, newId))
        }

    private fun renameInteraction(oldId: String, newId: String): DocumentEdit<RenameResult> {
        if (oldId == InteractionIds.HAND_OFF && newId != oldId) {
            val message = "Code asks for interaction '$oldId' by name; it cannot be renamed"
            return refused(RenameResult.InvalidId(message))
        }
        return renameEntry(InteractionCollection, oldId, newId) { next ->
            next.renameInPlot(ConditionIdKind.INTERACTION, oldId, newId)
        }
    }

    /** Renames an entry of a flat catalog; [cascade] carries what names it. */
    private fun <T : Any> renameEntry(
        collection: CatalogCollection<T>,
        oldId: String,
        newId: String,
        cascade: (EditorDocument) -> EditorDocument,
    ): DocumentEdit<RenameResult> {
        val selection = collection.selectionOf(newId)
        if (oldId == newId) return renamed(selection)
        val label = collection.label.replaceFirstChar(Char::uppercase)
        val original = collection.find(document, oldId)
            ?: return refused(RenameResult.NotFound("$label '$oldId' not found"))
        if (collection.contains(document, newId)) {
            return refused(RenameResult.Collision("$label id '$newId' already exists"))
        }
        return renamed(selection, cascade(collection.replace(document, oldId, collection.withId(original, newId))))
    }

    private fun renameProduct(oldId: String, newId: String): DocumentEdit<RenameResult> {
        if (oldId == newId) return renamed(AssetSelection.Product(newId))
        val catalog = document.shopCatalog
        val original = catalog.products.firstOrNull { it.id == oldId }
            ?: return refused(RenameResult.NotFound("Product '$oldId' not found"))
        if (catalog.products.any { it.id == newId }) {
            return refused(RenameResult.Collision("Product id '$newId' already exists"))
        }
        val products = catalog.products.toMutableList()
        products[products.indexOf(original)] = original.copy(id = newId)
        val machines = catalog.machines.map { renameProductRefsInMachine(it, oldId, newId) }
        val workers = catalog.workers.map { renameProductRefsInWorker(it, oldId, newId) }
        val levels = document.levelCatalog.levels.map { renameProductRefsInLevel(it, oldId, newId) }
        val next = document.copy(
            shopCatalog = catalog.copy(products = products, machines = machines, workers = workers),
            levelCatalog = document.levelCatalog.copy(levels = levels),
            translations = document.translations.renameId("products", oldId, newId),
        )
        return renamed(
            AssetSelection.Product(newId),
            next.renameInPlot(ConditionIdKind.PRODUCT, oldId, newId),
        )
    }

    private fun renameWorker(oldId: String, newId: String): DocumentEdit<RenameResult> {
        if (oldId == newId) return renamed(AssetSelection.Worker(newId))
        val catalog = document.shopCatalog
        val original = catalog.workers.firstOrNull { it.id == oldId }
            ?: return refused(RenameResult.NotFound("Worker '$oldId' not found"))
        if (catalog.workers.any { it.id == newId }) {
            return refused(RenameResult.Collision("Worker id '$newId' already exists"))
        }
        val workers = catalog.workers.toMutableList()
        workers[workers.indexOf(original)] = original.copy(id = newId)
        val withRefs = workers.map { renameWorkerRefsInWorker(it, oldId, newId) }
        val machines = catalog.machines.map { renameWorkerRefsInMachine(it, oldId, newId) }
        val levels = document.levelCatalog.levels.map { renameWorkerRefsInLevel(it, oldId, newId) }
        val next = document.copy(
            shopCatalog = catalog.copy(workers = withRefs, machines = machines),
            levelCatalog = document.levelCatalog.copy(levels = levels),
            translations = document.translations.renameId("workers", oldId, newId),
        ).withVisitorWorker(oldId, newId)
        return renamed(
            AssetSelection.Worker(newId),
            next.renameInPlot(ConditionIdKind.WORKER, oldId, newId),
        )
    }

    private fun renameMachine(oldId: String, newId: String): DocumentEdit<RenameResult> {
        if (oldId == newId) return renamed(AssetSelection.Machine(newId))
        val catalog = document.shopCatalog
        val original = catalog.machines.firstOrNull { it.id == oldId }
            ?: return refused(RenameResult.NotFound("Machine '$oldId' not found"))
        if (catalog.machines.any { it.id == newId }) {
            return refused(RenameResult.Collision("Machine id '$newId' already exists"))
        }
        val machines = catalog.machines.toMutableList()
        machines[machines.indexOf(original)] = original.copy(id = newId)
        val withRefs = machines.map { renameMachineRefsInMachine(it, oldId, newId) }
        val levels = document.levelCatalog.levels.map { renameMachineRefsInLevel(it, oldId, newId) }
        val next = document.copy(
            shopCatalog = catalog.copy(machines = withRefs),
            levelCatalog = document.levelCatalog.copy(levels = levels),
            translations = document.translations.renameId("machines", oldId, newId),
        )
        return renamed(
            AssetSelection.Machine(newId),
            next.renameInPlot(ConditionIdKind.MACHINE, oldId, newId),
        )
    }

    private fun renameLevel(oldId: String, newId: String): DocumentEdit<RenameResult> {
        if (oldId == newId) return renamed(AssetSelection.Level(newId))
        val catalog = document.levelCatalog
        val original = catalog.levels.firstOrNull { it.id == oldId }
            ?: return refused(RenameResult.NotFound("Level '$oldId' not found"))
        if (catalog.levels.any { it.id == newId }) {
            return refused(RenameResult.Collision("Level id '$newId' already exists"))
        }
        val levels = catalog.levels.toMutableList()
        levels[levels.indexOf(original)] = original.copy(id = newId)
        val withRefs = levels.map { renameLevelRefsInLevel(it, oldId, newId) }
        val next = document.copy(
            levelCatalog = catalog.copy(levels = withRefs),
            factoryMap = MapReferences(document.factoryMap).renameLevel(oldId, newId),
            translations = document.translations.renameId("levels", oldId, newId),
        ).withHintLevel(oldId, newId)
        return renamed(
            AssetSelection.Level(newId),
            next.renameInPlot(ConditionIdKind.LEVEL, oldId, newId),
        )
    }

    private fun renameBlueprint(oldPath: String, newId: String): DocumentEdit<RenameResult> {
        val original = document.blueprints[oldPath]
            ?: return refused(RenameResult.NotFound("Blueprint at '$oldPath' not found"))
        val newPath = AssetPaths.blueprint(newId)
        if (original.id == newId && oldPath == newPath) return renamed(AssetSelection.Blueprint(newPath))
        if (newPath != oldPath && newPath in document.blueprints) {
            return refused(RenameResult.Collision("Blueprint at '$newPath' already exists"))
        }
        if (document.blueprints.entries.any { it.key != oldPath && it.value.id == newId }) {
            return refused(RenameResult.Collision("Blueprint id '$newId' already exists"))
        }
        val updated = original.copy(id = newId)
        val blueprints = document.blueprints.entries.associate { (path, blueprint) ->
            if (path == oldPath) newPath to updated else path to blueprint
        }
        val levels = document.levelCatalog.levels.map { level ->
            if (level.shopAssetPath == oldPath) level.copy(shopAssetPath = newPath) else level
        }
        return renamed(
            AssetSelection.Blueprint(newPath),
            document.copy(blueprints = blueprints, levelCatalog = document.levelCatalog.copy(levels = levels)),
        )
    }

    private fun renameProductRefsInMachine(machine: MachineSpec, oldId: String, newId: String): MachineSpec {
        val productIds = machine.productIds.map { if (it == oldId) newId else it }
        val recipe = machine.recipe?.let {
            val outputProductId = if (it.outputProductId == oldId) newId else it.outputProductId
            val inputs = it.inputs.map { input ->
                if (input.productId == oldId) input.copy(productId = newId) else input
            }
            if (outputProductId == it.outputProductId && inputs == it.inputs) it
            else it.copy(outputProductId = outputProductId, inputs = inputs)
        }
        return if (productIds == machine.productIds && recipe == machine.recipe) machine
        else machine.copy(productIds = productIds, recipe = recipe)
    }

    private fun renameProductRefsInWorker(worker: WorkerProfile, oldId: String, newId: String): WorkerProfile {
        val updated = worker.roleProfiles.map { profile ->
            val rewritten = profile.acceptedProductIds.map { if (it == oldId) newId else it }
            if (rewritten == profile.acceptedProductIds) profile else profile.copy(acceptedProductIds = rewritten)
        }
        return if (updated == worker.roleProfiles) worker else worker.copy(roleProfiles = updated)
    }

    private fun renameProductRefsInLevel(level: LevelDefinition, oldId: String, newId: String): LevelDefinition =
        level.copy(targetProductIds = level.targetProductIds.map { if (it == oldId) newId else it })

    private fun renameWorkerRefsInWorker(worker: WorkerProfile, oldId: String, newId: String): WorkerProfile {
        val tree = worker.upgradeTree?.let { rewriteTree(it, oldId, newId) }
        return if (tree == worker.upgradeTree) worker else worker.copy(upgradeTree = tree)
    }

    private fun renameWorkerRefsInMachine(machine: MachineSpec, oldId: String, newId: String): MachineSpec {
        val ids = machine.minimumOperatorWorkerIds.map { if (it == oldId) newId else it }
        return if (ids == machine.minimumOperatorWorkerIds) machine
        else machine.copy(minimumOperatorWorkerIds = ids)
    }

    private fun renameWorkerRefsInLevel(level: LevelDefinition, oldId: String, newId: String): LevelDefinition {
        val ids = level.availableWorkerIds.map { if (it == oldId) newId else it }
        val upgrades = level.availableUpgradeIds.map { if (it == oldId) newId else it }
        return if (ids == level.availableWorkerIds && upgrades == level.availableUpgradeIds) level
        else level.copy(availableWorkerIds = ids, availableUpgradeIds = upgrades)
    }

    private fun renameMachineRefsInMachine(machine: MachineSpec, oldId: String, newId: String): MachineSpec {
        val tree = machine.upgradeTree?.let { rewriteTree(it, oldId, newId) }
        return if (tree == machine.upgradeTree) machine else machine.copy(upgradeTree = tree)
    }

    private fun renameMachineRefsInLevel(level: LevelDefinition, oldId: String, newId: String): LevelDefinition {
        val ids = level.availableMachineIds.map { if (it == oldId) newId else it }
        val upgrades = level.availableUpgradeIds.map { if (it == oldId) newId else it }
        return if (ids == level.availableMachineIds && upgrades == level.availableUpgradeIds) level
        else level.copy(availableMachineIds = ids, availableUpgradeIds = upgrades)
    }

    private fun renameLevelRefsInLevel(level: LevelDefinition, oldId: String, newId: String): LevelDefinition {
        val recommended = if (level.recommendedNextLevelId == oldId) newId else level.recommendedNextLevelId
        val supplying = level.supplyingLevelIds.map { if (it == oldId) newId else it }
        return level.copy(recommendedNextLevelId = recommended, supplyingLevelIds = supplying)
    }

    private fun rewriteTree(tree: BinaryUpgradeTree, oldId: String, newId: String): BinaryUpgradeTree {
        val left = if (tree.leftUpgradeId == oldId) newId else tree.leftUpgradeId
        val right = if (tree.rightUpgradeId == oldId) newId else tree.rightUpgradeId
        return if (left == tree.leftUpgradeId && right == tree.rightUpgradeId) tree
        else tree.copy(leftUpgradeId = left, rightUpgradeId = right)
    }
}
