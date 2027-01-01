package com.faultory.editor.model

import com.faultory.editor.repository.AssetPaths
import com.faultory.editor.ui.tree.AssetSelection

sealed class DuplicateResult {
    data class Success(val newSelection: AssetSelection) : DuplicateResult()
    data class Collision(val message: String) : DuplicateResult()
    data class NotFound(val message: String) : DuplicateResult()
    data class InvalidId(val message: String) : DuplicateResult()
    data class Refused(val message: String) : DuplicateResult()
}

class Duplicator(private val document: EditorDocument) {
    fun duplicate(selection: AssetSelection, newId: String): DocumentEdit<DuplicateResult> {
        if (newId.isBlank()) return refused(DuplicateResult.InvalidId("New id must not be blank"))
        return duplicateSelected(selection, newId)
    }

    private fun duplicateSelected(selection: AssetSelection, newId: String): DocumentEdit<DuplicateResult> =
        when (selection) {
            is AssetSelection.ShopCatalogEntry -> duplicateShopEntry(selection, newId)
            is AssetSelection.Visitor -> duplicateEntry(VisitorCollection, selection.id, newId)
            is AssetSelection.Level -> duplicateLevel(selection.id, newId)
            is AssetSelection.Blueprint -> duplicateBlueprint(selection.shopAssetPath, newId)
            is AssetSelection.Scenery -> duplicateEntry(selection.kind.collection, selection.id, newId)
            is AssetSelection.MapElement -> duplicateEntry(selection.kind.collection, selection.id, newId)
            is AssetSelection.Encounter -> duplicateEntry(EncounterCollection, selection.id, newId)
            is AssetSelection.NamedCondition -> duplicateEntry(NamedConditionCollection, selection.id, newId)
            is AssetSelection.Hint -> duplicateEntry(HintCollection, selection.id, newId)
            is AssetSelection.Interaction -> duplicateEntry(InteractionCollection, selection.id, newId)
            AssetSelection.MapRoot, AssetSelection.TutorialRoot, AssetSelection.InteractionsRoot,
            is AssetSelection.InterfaceTexts, AssetSelection.InterfaceTheme, AssetSelection.Sounds,
            AssetSelection.Effects ->
                refused(DuplicateResult.InvalidId("Only an entry of a list can be duplicated"))
        }

    private fun duplicateShopEntry(
        selection: AssetSelection.ShopCatalogEntry,
        newId: String,
    ): DocumentEdit<DuplicateResult> = when (selection) {
        is AssetSelection.Product -> duplicateEntry(ProductCollection, selection.id, newId)
        is AssetSelection.Worker -> duplicateEntry(WorkerCollection, selection.id, newId)
        is AssetSelection.Machine -> duplicateEntry(MachineCollection, selection.id, newId)
        is AssetSelection.Costume -> duplicateEntry(CostumeCollection, selection.id, newId)
    }

    private fun refused(result: DuplicateResult) = DocumentEdit(result, document)

    private fun <T : Any> duplicateEntry(
        collection: CatalogCollection<T>,
        originalId: String,
        newId: String,
    ): DocumentEdit<DuplicateResult> {
        val label = collection.label.replaceFirstChar(Char::uppercase)
        val original = collection.find(document, originalId)
            ?: return refused(DuplicateResult.NotFound("$label '$originalId' not found"))
        if (collection.contains(document, newId)) {
            return refused(DuplicateResult.Collision("$label id '$newId' already exists"))
        }
        return DocumentEdit(
            DuplicateResult.Success(collection.selectionOf(newId)),
            collection.add(document, collection.withId(original, newId)),
        )
    }

    /** The copy gets its own shop and building, and no supply link: each link needs its own map belt. */
    private fun duplicateLevel(originalId: String, newId: String): DocumentEdit<DuplicateResult> {
        val original = LevelCollection.find(document, originalId)
            ?: return refused(DuplicateResult.NotFound("Level '$originalId' not found"))
        if (LevelCollection.contains(document, newId)) {
            return refused(DuplicateResult.Collision("Level id '$newId' already exists"))
        }
        val shop = document.blueprints[original.shopAssetPath]
            ?: return refused(DuplicateResult.NotFound("Level '$originalId' has no blueprint to copy"))
        val size = document.factoryMap.buildings.firstOrNull { it.levelId == originalId }?.area
        val width = size?.width ?: BUILDING_WIDTH
        val height = size?.height ?: BUILDING_HEIGHT
        LevelCollection.refusal(document, newId, width, height)?.let { return refused(duplicateRefusal(it)) }
        val copy = original.copy(
            id = newId,
            shopAssetPath = AssetPaths.blueprint(newId),
            supplyingLevelIds = emptyList(),
        )
        val area = checkNotNull(document.factoryMap.freeBuildingArea(width, height))
        return DocumentEdit(
            DuplicateResult.Success(AssetSelection.Level(newId)),
            LevelCollection.addWithShop(document, copy, shop.copy(id = newId), area),
        )
    }

    private fun duplicateRefusal(refusal: CreateResult): DuplicateResult = when (refusal) {
        is CreateResult.Collision -> DuplicateResult.Collision(refusal.message)
        is CreateResult.InvalidId -> DuplicateResult.InvalidId(refusal.message)
        is CreateResult.Refused -> DuplicateResult.Refused(refusal.message)
        is CreateResult.Success -> error("A success refuses nothing")
    }

    private fun duplicateBlueprint(shopAssetPath: String, newId: String): DocumentEdit<DuplicateResult> {
        val original = document.blueprints[shopAssetPath]
            ?: return refused(DuplicateResult.NotFound("Blueprint '$shopAssetPath' not found"))
        val newPath = AssetPaths.blueprint(newId)
        if (newPath in document.blueprints) {
            return refused(DuplicateResult.Collision("Blueprint at '$newPath' already exists"))
        }
        if (document.blueprints.values.any { it.id == newId }) {
            return refused(DuplicateResult.Collision("Blueprint id '$newId' already exists"))
        }
        return DocumentEdit(
            DuplicateResult.Success(AssetSelection.Blueprint(newPath)),
            document.copy(blueprints = document.blueprints + (newPath to original.copy(id = newId))),
        )
    }
}
