package com.faultory.editor.ui.tree

import com.faultory.core.content.BinaryUpgradeTree
import com.faultory.core.content.LevelCatalog
import com.faultory.editor.model.CatalogCollection
import com.faultory.editor.model.MachineCollection
import com.faultory.editor.model.ProductCollection
import com.faultory.editor.model.SceneryKind
import com.faultory.editor.model.WorkerCollection
import com.faultory.editor.repository.AssetRepository

object TreeNodeFactories {
    fun buildItemsNode(repository: AssetRepository): AssetTreeNode {
        val itemsNode = AssetTreeNode(label = "Items", selection = null)
        itemsNode.add(buildCatalogNode(repository, ProductCollection))
        itemsNode.add(
            buildCatalogNode(repository, WorkerCollection) { id ->
                repository.shopCatalog.workers.firstOrNull { it.id == id }?.upgradeTree
            }
        )
        itemsNode.add(
            buildCatalogNode(repository, MachineCollection) { id ->
                repository.shopCatalog.machines.firstOrNull { it.id == id }?.upgradeTree
            }
        )
        return itemsNode
    }

    fun buildScenesNode(levelCatalog: LevelCatalog): AssetTreeNode {
        val scenesNode = AssetTreeNode(label = "Scenes", selection = null)
        levelCatalog.levels
            .sortedBy { it.id }
            .forEach { level ->
                val levelNode = AssetTreeNode(
                    label = level.id,
                    selection = AssetSelection.Level(level.id),
                )
                levelNode.add(
                    AssetTreeNode(
                        label = "Blueprint: ${level.shopAssetPath}",
                        selection = AssetSelection.Blueprint(level.shopAssetPath),
                    )
                )
                scenesNode.add(levelNode)
            }
        return scenesNode
    }

    /** One group per scenery catalog. */
    fun buildSceneryNode(repository: AssetRepository): AssetTreeNode {
        val sceneryNode = AssetTreeNode(label = "Scenery", selection = null)
        SceneryKind.entries.forEach { kind -> sceneryNode.add(buildCatalogNode(repository, kind.collection)) }
        return sceneryNode
    }

    /**
     * The rows of one catalog group: its entries by id, then a row that creates a new one. The create
     * row is always there, so an empty catalog still offers a way to add its first entry.
     */
    fun catalogRows(repository: AssetRepository, collection: CatalogCollection<*>): List<CatalogRow> =
        collection.ids(repository).sorted().map { CatalogRow.Entry(it, collection.selectionOf(it)) } +
            CatalogRow.Create(collection)

    /** A group listing [collection]'s rows; [upgradeTreeOf] adds upgrade links under an entry that has them. */
    private fun buildCatalogNode(
        repository: AssetRepository,
        collection: CatalogCollection<*>,
        upgradeTreeOf: (String) -> BinaryUpgradeTree? = { null },
    ): AssetTreeNode {
        val node = AssetTreeNode(label = collection.pluralLabel, selection = null)
        catalogRows(repository, collection).forEach { row ->
            node.add(
                when (row) {
                    is CatalogRow.Entry -> AssetTreeNode(label = row.id, selection = row.selection).also {
                        addUpgradeLinks(it, upgradeTreeOf(row.id), collection::selectionOf)
                    }
                    is CatalogRow.Create -> AssetTreeNode(
                        label = "+ New ${row.collection.label}…",
                        selection = null,
                        createIn = row.collection,
                    )
                }
            )
        }
        return node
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
