package com.faultory.editor.ui.tree

import com.faultory.core.content.BinaryUpgradeTree
import com.faultory.editor.i18n.InterfaceTextsPage
import com.faultory.editor.model.CatalogCollection
import com.faultory.editor.model.CostumeCollection
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.EncounterCollection
import com.faultory.editor.model.HintCollection
import com.faultory.editor.model.InteractionCollection
import com.faultory.editor.model.LevelCollection
import com.faultory.editor.model.NamedConditionCollection
import com.faultory.editor.model.MachineCollection
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.model.ProductCollection
import com.faultory.editor.model.SceneryKind
import com.faultory.editor.model.VisitorCollection
import com.faultory.editor.model.WorkerCollection

object TreeNodeFactories {
    fun buildItemsNode(document: EditorDocument): AssetTreeNode {
        val itemsNode = AssetTreeNode(label = "Items", selection = null)
        itemsNode.add(buildCatalogNode(document, ProductCollection))
        itemsNode.add(
            buildCatalogNode(document, WorkerCollection) { id ->
                document.shopCatalog.workers.firstOrNull { it.id == id }?.upgradeTree
            }
        )
        itemsNode.add(
            buildCatalogNode(document, MachineCollection) { id ->
                document.shopCatalog.machines.firstOrNull { it.id == id }?.upgradeTree
            }
        )
        itemsNode.add(buildCatalogNode(document, CostumeCollection))
        itemsNode.add(buildCatalogNode(document, VisitorCollection))
        return itemsNode
    }

    /** The levels, each with its blueprint, then the blueprints that no level names. */
    fun buildScenesNode(document: EditorDocument): AssetTreeNode {
        val scenesNode = AssetTreeNode(label = "Scenes", selection = null)
        catalogRows(document, LevelCollection).forEach { row ->
            val node = rowNode(row)
            val level = (row as? CatalogRow.Entry)?.let { LevelCollection.find(document, it.id) }
            if (level != null) {
                node.add(
                    AssetTreeNode(
                        label = "Blueprint: ${level.shopAssetPath}",
                        selection = AssetSelection.Blueprint(level.shopAssetPath),
                    )
                )
            }
            scenesNode.add(node)
        }
        val unusedNode = AssetTreeNode(label = "Unused blueprints", selection = null)
        unusedBlueprints(document).forEach {
            unusedNode.add(AssetTreeNode(label = it, selection = AssetSelection.Blueprint(it)))
        }
        scenesNode.add(unusedNode)
        return scenesNode
    }

    /** The paths of the blueprints that no level names. */
    fun unusedBlueprints(document: EditorDocument): List<String> {
        val used = document.levelCatalog.levels.map { it.shopAssetPath }.toSet()
        return document.blueprints.keys.filterNot { it in used }.sorted()
    }

    /** One group per scenery catalog. */
    fun buildSceneryNode(document: EditorDocument): AssetTreeNode {
        val sceneryNode = AssetTreeNode(label = "Scenery", selection = null)
        SceneryKind.entries.forEach { kind -> sceneryNode.add(buildCatalogNode(document, kind.collection)) }
        return sceneryNode
    }

    /** What the plot is made of. */
    fun buildPlotNode(document: EditorDocument): AssetTreeNode {
        val plotNode = AssetTreeNode(label = "Plot", selection = null)
        plotNode.add(buildCatalogNode(document, EncounterCollection))
        plotNode.add(buildCatalogNode(document, NamedConditionCollection))
        return plotNode
    }

    /** The tutorial hints, under a root that holds their shared timing. */
    fun buildTutorialNode(document: EditorDocument): AssetTreeNode {
        val tutorialNode = AssetTreeNode(label = HintCollection.pluralLabel, selection = AssetSelection.TutorialRoot)
        addCatalogRows(tutorialNode, document, HintCollection)
        return tutorialNode
    }

    /** The worker interactions, under a root that reports what the catalog lacks. */
    fun buildInteractionsNode(document: EditorDocument): AssetTreeNode {
        val node = AssetTreeNode(
            label = InteractionCollection.pluralLabel,
            selection = AssetSelection.InteractionsRoot,
        )
        addCatalogRows(node, document, InteractionCollection)
        return node
    }

    /** One entry per key prefix, then a row that adds a language. */
    fun buildInterfaceTextsNode(): AssetTreeNode {
        val textsNode = AssetTreeNode(label = "Interface texts", selection = null)
        InterfaceTextsPage.groups.forEach { group ->
            textsNode.add(AssetTreeNode(label = group, selection = AssetSelection.InterfaceTexts(group)))
        }
        textsNode.add(AssetTreeNode(label = "+ Add language…", selection = null, addsLanguage = true))
        return textsNode
    }

    /** The factory map, with one group per list of its elements. */
    fun buildMapNode(document: EditorDocument): AssetTreeNode {
        val mapNode = AssetTreeNode(label = "Factory map", selection = AssetSelection.MapRoot)
        MapElementKind.entries.forEach { kind -> mapNode.add(buildCatalogNode(document, kind.collection)) }
        return mapNode
    }

    /**
     * The rows of one catalog group: its entries by id, then a row that creates a new one. The create
     * row is always there, so an empty catalog still offers a way to add its first entry.
     */
    fun catalogRows(document: EditorDocument, collection: CatalogCollection<*>): List<CatalogRow> =
        collection.ids(document).sorted().map { CatalogRow.Entry(it, collection.selectionOf(it)) } +
            CatalogRow.Create(collection)

    /** A group listing [collection]'s rows; [upgradeTreeOf] adds upgrade links under an entry that has them. */
    private fun buildCatalogNode(
        document: EditorDocument,
        collection: CatalogCollection<*>,
        upgradeTreeOf: (String) -> BinaryUpgradeTree? = { null },
    ): AssetTreeNode {
        val node = AssetTreeNode(label = collection.pluralLabel, selection = null)
        addCatalogRows(node, document, collection, upgradeTreeOf)
        return node
    }

    private fun addCatalogRows(
        node: AssetTreeNode,
        document: EditorDocument,
        collection: CatalogCollection<*>,
        upgradeTreeOf: (String) -> BinaryUpgradeTree? = { null },
    ) {
        catalogRows(document, collection).forEach { row ->
            val child = rowNode(row)
            if (row is CatalogRow.Entry) addUpgradeLinks(child, upgradeTreeOf(row.id), collection::selectionOf)
            node.add(child)
        }
    }

    private fun rowNode(row: CatalogRow): AssetTreeNode = when (row) {
        is CatalogRow.Entry -> AssetTreeNode(label = row.id, selection = row.selection)
        is CatalogRow.Create -> AssetTreeNode(
            label = "+ New ${row.collection.label}…",
            selection = null,
            createIn = row.collection,
        )
    }

    private fun addUpgradeLinks(
        parent: AssetTreeNode,
        upgradeTree: BinaryUpgradeTree?,
        toSelection: (String) -> AssetSelection,
    ) {
        if (upgradeTree == null) return
        upgradeTree.upgradeIds().forEach { upgradeId ->
            parent.add(
                AssetTreeNode(
                    label = "↪ $upgradeId",
                    selection = toSelection(upgradeId),
                    isLink = true,
                )
            )
        }
    }
}
