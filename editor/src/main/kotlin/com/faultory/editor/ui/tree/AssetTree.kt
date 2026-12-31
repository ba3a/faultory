package com.faultory.editor.ui.tree

import com.badlogic.gdx.Input
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.faultory.editor.model.CatalogCollection
import com.faultory.editor.model.EditorDocument
import com.kotcrab.vis.ui.widget.VisTree

class AssetTree(
    document: EditorDocument,
    private val selectionBus: SelectionBus = SelectionBus,
) : VisTree<AssetTreeNode, AssetSelection>() {

    var onContextMenu: ((AssetSelection) -> Unit)? = null

    /** Called when a "+ New …" row is clicked, with the catalog to add an entry to. */
    var onCreate: ((CatalogCollection<*>) -> Unit)? = null

    /** Called when the "+ Add language…" row is clicked. */
    var onAddLanguage: (() -> Unit)? = null

    private val primaryIndex: Map<AssetSelection, AssetTreeNode>

    init {
        val itemsNode = TreeNodeFactories.buildItemsNode(document)
        val scenesNode = TreeNodeFactories.buildScenesNode(document)
        val sceneryNode = TreeNodeFactories.buildSceneryNode(document)
        val mapNode = TreeNodeFactories.buildMapNode(document)
        add(itemsNode)
        add(scenesNode)
        add(sceneryNode)
        add(mapNode)
        val plotNode = TreeNodeFactories.buildPlotNode(document)
        add(plotNode)
        val tutorialNode = TreeNodeFactories.buildTutorialNode(document)
        add(tutorialNode)
        val interactionsNode = TreeNodeFactories.buildInteractionsNode(document)
        add(interactionsNode)
        itemsNode.expandAll()
        scenesNode.expandAll()
        sceneryNode.expandAll()
        mapNode.expandAll()
        plotNode.expandAll()
        tutorialNode.expandAll()
        interactionsNode.expandAll()

        val textsNode = TreeNodeFactories.buildInterfaceTextsNode()
        add(textsNode)
        textsNode.expandAll()
        add(AssetTreeNode(label = "Interface theme", selection = AssetSelection.InterfaceTheme))
        add(AssetTreeNode(label = "Sounds", selection = AssetSelection.Sounds))
        add(AssetTreeNode(label = "Effects", selection = AssetSelection.Effects))

        primaryIndex = buildPrimaryIndex()
        highlight(selectionBus.current)

        addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent, actor: Actor) {
                val node = selection.lastSelected
                if (node == null) {
                    selectionBus.select(null)
                    return
                }
                if (node.isLink) {
                    val target = node.selection?.let { primaryIndex[it] }
                    if (target != null) {
                        target.expandTo()
                        selection.set(target)
                    }
                    return
                }
                selectionBus.select(node.selection)
            }
        })

        addListener(object : ClickListener(Input.Buttons.LEFT) {
            override fun clicked(event: InputEvent, x: Float, y: Float) {
                val node = getNodeAt(y) ?: return
                if (node.addsLanguage) onAddLanguage?.invoke()
                node.createIn?.let { onCreate?.invoke(it) }
            }
        })

        addListener(object : ClickListener(Input.Buttons.RIGHT) {
            override fun clicked(event: InputEvent, x: Float, y: Float) {
                val node = getNodeAt(y) ?: return
                if (node.isLink) return
                val target = node.selection ?: return
                selection.set(node)
                selectionBus.select(target) { onContextMenu?.invoke(target) }
            }
        })
    }

    /** Shows [current] as selected, without selecting it anew: after a rebuild or a canvas pick. */
    fun highlight(current: AssetSelection?) {
        val node = current?.let { primaryIndex[it] }
        if (current != null && node == null) return
        node?.expandTo()
        selection.setProgrammaticChangeEvents(false)
        if (node == null) selection.clear() else selection.set(node)
        selection.setProgrammaticChangeEvents(true)
    }

    private fun buildPrimaryIndex(): Map<AssetSelection, AssetTreeNode> {
        val map = mutableMapOf<AssetSelection, AssetTreeNode>()
        rootNodes.forEach { collectPrimary(it, map) }
        return map
    }

    private fun collectPrimary(
        node: AssetTreeNode,
        map: MutableMap<AssetSelection, AssetTreeNode>,
    ) {
        if (!node.isLink && node.selection != null) {
            map.putIfAbsent(node.selection, node)
        }
        node.children.forEach { collectPrimary(it, map) }
    }
}
