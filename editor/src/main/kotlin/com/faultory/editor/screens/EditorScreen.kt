package com.faultory.editor.screens

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.ScreenAdapter
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Window
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.utils.ScreenUtils
import com.badlogic.gdx.utils.viewport.ScreenViewport
import com.faultory.editor.backup.BackupService
import com.faultory.editor.model.AddLanguageResult
import com.faultory.editor.model.CreateResult
import com.faultory.editor.model.DeleteResult
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.EncounterCollection
import com.faultory.editor.model.HintCollection
import com.faultory.editor.model.NamedConditionCollection
import com.faultory.editor.model.ReferenceIndex
import com.faultory.editor.model.RenameResult
import com.faultory.editor.model.CatalogCollection
import com.faultory.editor.ui.dialogs.AddLanguageDialog
import com.faultory.editor.ui.dialogs.BakeAtlasDialog
import com.faultory.editor.ui.dialogs.ConfirmDialog
import com.faultory.editor.ui.dialogs.DuplicateDialog
import com.faultory.editor.ui.dialogs.FindReferencesDialog
import com.faultory.editor.ui.dialogs.NewIdDialog
import com.faultory.editor.ui.dialogs.RenameDialog
import com.faultory.editor.ui.inspector.Inspector
import com.faultory.editor.ui.map.MapCanvasPanel
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.AssetTree
import com.faultory.editor.ui.tree.SelectionBus
import com.kotcrab.vis.ui.widget.PopupMenu
import com.faultory.editor.validation.ValidationIssue
import com.faultory.editor.validation.ValidatorRegistry
import com.kotcrab.vis.ui.widget.Menu
import com.kotcrab.vis.ui.widget.MenuBar
import com.kotcrab.vis.ui.widget.MenuItem
import com.kotcrab.vis.ui.widget.VisLabel
import com.kotcrab.vis.ui.widget.VisScrollPane
import com.kotcrab.vis.ui.widget.VisSplitPane
import com.kotcrab.vis.ui.widget.VisTable
import com.kotcrab.vis.ui.widget.VisTextButton
import com.faultory.editor.ui.scrollWhileHovered

class EditorScreen(
    private val session: EditorSession? = null,
    private val baseTitle: String = "Faultory Asset Editor",
) : ScreenAdapter() {
    private val stage = Stage(ScreenViewport())
    private val root = VisTable()
    private val menuBar = MenuBar()
    private val toolbar = VisTable()
    private val saveButton = VisTextButton("Save")
    private val leftPanel = VisTable()
    private val rightPanel = VisTable()
    private val inspector: Inspector? = session?.let { Inspector(it) }
    private val mapCanvas: MapCanvasPanel? = session?.let { MapCanvasPanel(it) }
    private var assetTree: AssetTree? = null
    private var isCanvasShown = false
    private val splitPane = VisSplitPane(leftPanel, rightPanel, false).apply {
        setSplitAmount(0.25f)
        setMinSplitAmount(0.1f)
        setMaxSplitAmount(0.6f)
    }

    private val dirtyListener: (Boolean) -> Unit = { dirty -> updateTitle(dirty) }
    private var hasBlockingErrors: Boolean = false
    private val validationListener: (List<ValidationIssue>) -> Unit = { issues ->
        hasBlockingErrors = ValidatorRegistry.hasBlockingErrors(issues)
        saveButton.isDisabled = hasBlockingErrors
    }
    private val structureListener: () -> Unit = { rebuildLeftPanel() }

    private val selectionListener: (AssetSelection?) -> Unit = { selection ->
        assetTree?.highlight(selection)
        val isMap = selection == AssetSelection.MapRoot || selection is AssetSelection.MapElement
        if (isMap != isCanvasShown) showRightPanel(isMap)
    }

    init {
        buildMenuBar()
        buildToolbar()
        buildLeftPanel()
        showRightPanel(withCanvas = false)
        SelectionBus.addListener(selectionListener)

        root.setFillParent(true)
        root.top()
        root.add(menuBar.table).growX().row()
        root.add(toolbar).growX().row()
        root.add(splitPane).grow()

        stage.addActor(root)
        stage.addListener(saveShortcutListener())
        stage.addCaptureListener(historyShortcutListener())
        session?.addDirtyListener(dirtyListener)
        session?.addStructureListener(structureListener)
        inspector?.addValidationListener(validationListener)
        inspector?.onStay = { assetTree?.highlight(SelectionBus.current) }
    }

    private fun updateTitle(dirty: Boolean) {
        val graphics = Gdx.graphics ?: return
        graphics.setTitle(if (dirty) "$baseTitle *" else baseTitle)
    }

    private fun buildMenuBar() {
        val fileMenu = Menu("File")
        fileMenu.addItem(menuItem("Save") { saveSession() })
        fileMenu.addSeparator()
        fileMenu.addItem(menuItem("Backup…") { exportBackup() })
        fileMenu.addItem(menuItem("Restore…") { openRestoreDialog() })
        fileMenu.addSeparator()
        fileMenu.addItem(menuItem("Exit") { Gdx.app.exit() })
        menuBar.addMenu(fileMenu)

        val editMenu = Menu("Edit")
        editMenu.addItem(menuItem("Undo") { undo() }.setShortcut("Ctrl+Z"))
        editMenu.addItem(menuItem("Redo") { redo() }.setShortcut("Ctrl+Y"))
        editMenu.addSeparator()
        CatalogCollection.creatable.forEach { collection ->
            editMenu.addItem(menuItem("New ${collection.label}…") { openCreateDialog(collection) })
        }
        editMenu.addItem(menuItem("Add language…") { openAddLanguageDialog() })
        editMenu.addSeparator()
        editMenu.addItem(menuItem("Duplicate…") { openDuplicateDialog() })
        editMenu.addItem(menuItem("Find references…") {
            val selection = SelectionBus.current
            if (selection == null) {
                ConfirmDialog.info(stage, "Find references", "Select an asset first.")
            } else {
                openFindReferences(selection)
            }
        })
        menuBar.addMenu(editMenu)

        val toolsMenu = Menu("Tools")
        toolsMenu.addItem(menuItem("Bake atlas…") { openBakeAtlasDialog() })
        menuBar.addMenu(toolsMenu)
    }

    private fun openBakeAtlasDialog() {
        val session = session ?: run {
            ConfirmDialog.info(stage, "Bake atlas", "No assets loaded.")
            return
        }
        BakeAtlasDialog.open(stage, session.repository.rootPath)
    }

    private fun openRestoreDialog() {
        val session = session ?: return
        val chooser = com.kotcrab.vis.ui.widget.file.FileChooser(
            com.kotcrab.vis.ui.widget.file.FileChooser.Mode.OPEN,
        )
        val backupsDir = session.repository.rootPath.resolve(BackupService.DEFAULT_DIR).toFile()
        if (backupsDir.isDirectory) {
            chooser.setDirectory(backupsDir)
        }
        chooser.selectionMode = com.kotcrab.vis.ui.widget.file.FileChooser.SelectionMode.FILES
        chooser.setListener(object : com.kotcrab.vis.ui.widget.file.FileChooserAdapter() {
            override fun selected(files: com.badlogic.gdx.utils.Array<com.badlogic.gdx.files.FileHandle>) {
                val file = files.firstOrNull() ?: return
                confirmAndRestore(file.file().toPath())
            }
        })
        stage.addActor(chooser.fadeIn())
    }

    private fun confirmAndRestore(bundle: java.nio.file.Path) {
        val message = "Replace all editor content with the bundle at:\n$bundle\n\nA pre-restore snapshot will be saved."
        ConfirmDialog(
            title = "Confirm Restore",
            message = message,
            confirmText = "Restore",
            onConfirm = { performRestore(bundle) },
        ).showOn(stage)
    }

    private fun performRestore(bundle: java.nio.file.Path) {
        val session = session ?: return
        try {
            val result = BackupService(session).restore(bundle)
            ConfirmDialog.info(
                stage,
                "Restore complete",
                "Restored from ${result.restoredFrom}\nPre-restore snapshot: ${result.preRestoreSnapshot}",
            )
        } catch (t: Throwable) {
            ConfirmDialog.info(stage, "Restore failed", t.message ?: t.toString())
        }
    }

    private fun exportBackup() {
        val session = session ?: return
        try {
            val path = BackupService(session).exportToDefaultDirectory()
            ConfirmDialog.info(stage, "Backup", "Backup written to $path")
        } catch (t: Throwable) {
            ConfirmDialog.info(stage, "Backup failed", t.message ?: t.toString())
        }
    }

    private fun showTreeContextMenu(selection: AssetSelection) {
        // The texts are fixed by the game's code: there is nothing to copy, rename, remove or look up.
        if (selection is AssetSelection.InterfaceTexts || selection == AssetSelection.TutorialRoot) return
        val menu = PopupMenu()
        // The map is one object, not an entry of a list: it has no id to copy, rename or remove.
        if (selection != AssetSelection.MapRoot) {
            menu.addItem(com.kotcrab.vis.ui.widget.MenuItem("Duplicate…").apply {
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent, actor: Actor) = openDuplicateDialog()
                })
            })
            menu.addItem(com.kotcrab.vis.ui.widget.MenuItem("Rename…").apply {
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent, actor: Actor) = openRenameDialog(selection)
                })
            })
            menu.addItem(com.kotcrab.vis.ui.widget.MenuItem("Delete…").apply {
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent, actor: Actor) = openDeleteDialog(selection)
                })
            })
        }
        menu.addItem(com.kotcrab.vis.ui.widget.MenuItem("Find references…").apply {
            addListener(object : ChangeListener() {
                override fun changed(event: ChangeEvent, actor: Actor) = openFindReferences(selection)
            })
        })
        val input = Gdx.input ?: return
        menu.showMenu(stage, input.x.toFloat(), stage.height - input.y.toFloat())
    }

    private fun openRenameDialog(selection: AssetSelection) {
        val session = session ?: return
        val currentId = currentIdOf(selection, session) ?: return
        val dialog = RenameDialog(
            title = "Rename ${labelFor(selection)}",
            prompt = "New id (will cascade through references and i18n files)",
            initialValue = currentId,
            onConfirm = { newId ->
                when (val result = session.rename(selection, newId)) {
                    is RenameResult.Success -> SelectionBus.select(result.newSelection)
                    is RenameResult.Collision -> ConfirmDialog.info(stage, "Rename failed", result.message)
                    is RenameResult.NotFound -> ConfirmDialog.info(stage, "Rename failed", result.message)
                    is RenameResult.InvalidId -> ConfirmDialog.info(stage, "Rename failed", result.message)
                }
            },
        )
        SelectionBus.leave { dialog.showOn(stage) }
    }

    /** The id a rename starts from; null when [selection] has none. */
    private fun currentIdOf(selection: AssetSelection, session: EditorSession): String? = when (selection) {
        is AssetSelection.Product -> selection.id
        is AssetSelection.Worker -> selection.id
        is AssetSelection.Machine -> selection.id
        is AssetSelection.Level -> selection.id
        is AssetSelection.Blueprint -> session.document.blueprints[selection.shopAssetPath]?.id
        is AssetSelection.Scenery -> selection.id
        is AssetSelection.MapElement -> selection.id
        is AssetSelection.Encounter -> selection.id
        is AssetSelection.NamedCondition -> selection.id
        is AssetSelection.Hint -> selection.id
        is AssetSelection.InterfaceTexts, AssetSelection.TutorialRoot, AssetSelection.MapRoot -> null
    }

    private fun openDeleteDialog(selection: AssetSelection) {
        val session = session ?: return
        val refs = ReferenceIndex(session.document).findReferencesTo(selection)
        val refsSummary = if (refs.isEmpty()) "No incoming references." else
            "Will cascade through ${refs.size} reference(s):\n" +
                refs.take(8).joinToString("\n") { " • ${it.description}" } +
                if (refs.size > 8) "\n …" else ""
        ConfirmDialog(
            title = "Delete ${labelFor(selection)}",
            message = "Permanently remove this asset and update referrers.\n\n$refsSummary",
            confirmText = "Delete",
            onConfirm = {
                SelectionBus.discardHeld()
                when (val result = session.delete(selection)) {
                    DeleteResult.Success -> SelectionBus.select(null)
                    is DeleteResult.NotFound -> ConfirmDialog.info(stage, "Delete failed", result.message)
                    is DeleteResult.Refused -> ConfirmDialog.info(stage, "Delete refused", result.message)
                }
            },
        ).showOn(stage)
    }

    private fun labelFor(selection: AssetSelection): String = when (selection) {
        is AssetSelection.Product -> "product"
        is AssetSelection.Worker -> "worker"
        is AssetSelection.Machine -> "machine"
        is AssetSelection.Level -> "level"
        is AssetSelection.Blueprint -> "blueprint"
        is AssetSelection.Scenery -> selection.kind.label
        is AssetSelection.MapElement -> selection.kind.label
        is AssetSelection.Encounter -> EncounterCollection.label
        is AssetSelection.NamedCondition -> NamedConditionCollection.label
        is AssetSelection.InterfaceTexts -> "interface texts"
        is AssetSelection.Hint -> HintCollection.label
        AssetSelection.TutorialRoot -> "tutorial"
        AssetSelection.MapRoot -> "factory map"
    }

    private fun rebuildLeftPanel() {
        leftPanel.clear()
        buildLeftPanel()
    }

    private fun openFindReferences(selection: AssetSelection) {
        val session = session ?: return
        FindReferencesDialog.open(stage, selection, ReferenceIndex(session.document))
    }

    private fun openCreateDialog(collection: CatalogCollection<*>) {
        val session = session ?: run {
            ConfirmDialog.info(stage, "New ${collection.label}", "No assets loaded.")
            return
        }
        val dialog = NewIdDialog(
            title = "New ${collection.label.replaceFirstChar(Char::uppercase)}",
            prompt = "New ${collection.label} id:",
            onConfirm = { newId ->
                when (val result = session.create(collection, newId)) {
                    is CreateResult.Success -> SelectionBus.select(result.newSelection)
                    is CreateResult.Collision -> ConfirmDialog.info(stage, "Create failed", result.message)
                    is CreateResult.InvalidId -> ConfirmDialog.info(stage, "Create failed", result.message)
                }
            },
        )
        SelectionBus.leave { dialog.showOn(stage) }
    }

    private fun openAddLanguageDialog() {
        val session = session ?: return
        val dialog = AddLanguageDialog { tag, displayName ->
            when (val result = session.addLanguage(tag, displayName)) {
                AddLanguageResult.Success -> SelectionBus.select(SelectionBus.current)
                is AddLanguageResult.Refused -> ConfirmDialog.info(stage, "Add language failed", result.message)
            }
        }
        SelectionBus.leave { dialog.showOn(stage) }
    }

    private fun openDuplicateDialog() {
        val session = session ?: return
        val selection = SelectionBus.current
        if (selection == null) {
            ConfirmDialog.info(stage, "Duplicate", "Select an asset to duplicate.")
            return
        }
        SelectionBus.leave {
            DuplicateDialog.open(stage, selection, session::duplicate) { SelectionBus.select(it) }
        }
    }

    private fun buildToolbar() {
        toolbar.left().pad(4f)
        saveButton.addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent, actor: Actor) = saveSession()
        })
        toolbar.add(saveButton)
    }

    private fun saveSession() {
        val session = session ?: return
        if (hasBlockingErrors) return
        if (!session.isDirty) return
        session.save()
    }

    private fun saveShortcutListener(): InputListener = object : InputListener() {
        override fun keyDown(event: InputEvent, keycode: Int): Boolean {
            if (keycode == Input.Keys.S && isCtrlPressed()) {
                saveSession()
                return true
            }
            return false
        }
    }

    /**
     * Undo and redo as capture listeners, so a focused text field does not apply its own undo. An
     * open dialog keeps the keys: the document must not change under it.
     */
    private fun historyShortcutListener(): InputListener = object : InputListener() {
        override fun keyDown(event: InputEvent, keycode: Int): Boolean {
            if (!isCtrlPressed() || stage.actors.any { it is Window }) return false
            val redo = keycode == Input.Keys.Y || keycode == Input.Keys.Z && isShiftPressed()
            if (!redo && keycode != Input.Keys.Z) return false
            if (redo) redo() else undo()
            event.stop()
            return true
        }
    }

    /** With an invalid value in the form, undo drops that value and nothing else. */
    private fun undo() {
        if (SelectionBus.isHeld) SelectionBus.discardHeld() else session?.undo()
    }

    private fun redo() = SelectionBus.leave { session?.redo() }

    private fun isCtrlPressed(): Boolean = isEitherPressed(Input.Keys.CONTROL_LEFT, Input.Keys.CONTROL_RIGHT)

    private fun isShiftPressed(): Boolean = isEitherPressed(Input.Keys.SHIFT_LEFT, Input.Keys.SHIFT_RIGHT)

    private fun isEitherPressed(left: Int, right: Int): Boolean {
        val input = Gdx.input ?: return false
        return input.isKeyPressed(left) || input.isKeyPressed(right)
    }

    private fun buildLeftPanel() {
        leftPanel.top()
        if (session == null) {
            leftPanel.add(VisLabel("No assets loaded")).pad(8f)
            return
        }
        val tree = AssetTree(session.document)
        tree.onContextMenu = { selection ->
            SelectionBus.select(selection)
            showTreeContextMenu(selection)
        }
        tree.onCreate = ::openCreateDialog
        tree.onAddLanguage = ::openAddLanguageDialog
        val scroll = VisScrollPane(tree).apply {
            setFadeScrollBars(false)
            setScrollingDisabled(true, false)
        }.scrollWhileHovered()
        leftPanel.add(scroll).grow().pad(4f)
        assetTree = tree
    }

    /** The inspector, with the map canvas between it and the tree while the map is selected. */
    private fun showRightPanel(withCanvas: Boolean) {
        isCanvasShown = withCanvas
        rightPanel.clear()
        rightPanel.top()
        if (inspector == null) {
            rightPanel.add(VisLabel("Inspector")).pad(8f)
            return
        }
        if (withCanvas && mapCanvas != null) {
            val split = VisSplitPane(mapCanvas, inspector.actor, false)
            split.setSplitAmount(CANVAS_SHARE)
            rightPanel.add(split).grow().pad(4f)
        } else {
            rightPanel.add(inspector.actor).grow().pad(4f)
        }
    }

    private fun menuItem(text: String, onClick: () -> Unit): MenuItem {
        val item = MenuItem(text)
        item.addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent, actor: Actor) = onClick()
        })
        return item
    }

    private fun showNotImplemented(feature: String) {
        ConfirmDialog.info(stage, "Not implemented", "$feature is not yet implemented.")
    }

    override fun show() {
        Gdx.input.inputProcessor = stage
    }

    override fun hide() {
        if (Gdx.input.inputProcessor === stage) {
            Gdx.input.inputProcessor = null
        }
    }

    override fun resize(width: Int, height: Int) {
        stage.viewport.update(width, height, true)
    }

    override fun render(delta: Float) {
        ScreenUtils.clear(0.1f, 0.1f, 0.1f, 1f)
        stage.act(delta)
        stage.draw()
    }

    override fun dispose() {
        session?.removeDirtyListener(dirtyListener)
        session?.removeStructureListener(structureListener)
        inspector?.removeValidationListener(validationListener)
        inspector?.dispose()
        SelectionBus.removeListener(selectionListener)
        mapCanvas?.dispose()
        stage.dispose()
    }

    private companion object {
        const val CANVAS_SHARE = 0.65f
    }
}
