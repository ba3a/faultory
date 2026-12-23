package com.faultory.editor.ui.inspector

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.ProductDefinition
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.MessageKey
import com.faultory.core.shop.ShopBlueprint
import com.faultory.editor.i18n.TranslationStore
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.EncounterCollection
import com.faultory.editor.model.NamedConditionCollection
import com.faultory.editor.model.PlotCollection
import com.faultory.editor.model.MachineCollection
import com.faultory.editor.model.ActorCollection
import com.faultory.editor.model.BeltCollection
import com.faultory.editor.model.BeltRoute
import com.faultory.editor.validation.IssueFix
import com.faultory.editor.model.MapCollection
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.model.MeetingCollection
import com.faultory.editor.model.PropCollection
import com.faultory.editor.model.RouteCollection
import com.faultory.editor.model.ProductCollection
import com.faultory.editor.model.WorkerCollection
import kotlinx.serialization.KSerializer
import com.faultory.editor.model.SceneryKind
import com.faultory.editor.model.SceneryCollection
import com.faultory.editor.repository.EditorJson
import com.faultory.editor.ui.dialogs.TranslationsDialog
import com.faultory.editor.ui.inspector.animations.AnimationTargets
import com.faultory.editor.ui.inspector.animations.AnimationsPanel
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.SelectionBus
import com.faultory.editor.util.FileDropBus
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener
import com.badlogic.gdx.utils.Array as GdxArray
import com.kotcrab.vis.ui.widget.VisCheckBox
import com.kotcrab.vis.ui.widget.VisLabel
import com.kotcrab.vis.ui.widget.VisScrollPane
import com.kotcrab.vis.ui.widget.VisSelectBox
import com.kotcrab.vis.ui.widget.VisTable
import com.kotcrab.vis.ui.widget.VisTextButton
import com.kotcrab.vis.ui.widget.VisTextField
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import com.faultory.editor.ui.scrollWhileHovered
import java.util.Locale

class Inspector(
    private val session: EditorSession,
    private val bus: SelectionBus = SelectionBus,
) {
    val actor: VisTable = VisTable()
    private val content = VisTable().apply { top().left() }
    private val scroll = VisScrollPane(content).apply {
        setFadeScrollBars(false)
        setScrollingDisabled(true, false)
    }.scrollWhileHovered()
    private val issuePanel = IssuePanel(::applyFix)
    private val validationListeners = mutableListOf<(List<com.faultory.editor.validation.ValidationIssue>) -> Unit>()
    var currentIssues: List<com.faultory.editor.validation.ValidationIssue> = emptyList()
        private set

    fun addValidationListener(listener: (List<com.faultory.editor.validation.ValidationIssue>) -> Unit) {
        validationListeners += listener
        listener(currentIssues)
    }

    fun removeValidationListener(listener: (List<com.faultory.editor.validation.ValidationIssue>) -> Unit) {
        validationListeners.remove(listener)
    }

    private val listener: (AssetSelection?) -> Unit = { render(it) }
    private val dropListener: (FileDropBus.Drop) -> Unit = { routeDrop(it) }
    private val currentAnimations = mutableListOf<AnimationsPanel>()
    private val localizable = VisTable().apply { top().left() }
    private var currentPreview: SceneryPreviewActor? = null
    private var currentSelectionIssues: List<com.faultory.editor.validation.ValidationIssue> = emptyList()
    private var currentSkinIssues: List<com.faultory.editor.validation.ValidationIssue> = emptyList()

    init {
        actor.top().left()
        actor.add(scroll).grow().pad(4f).row()
        actor.add(issuePanel.actor).growX().pad(4f).row()
        bus.addListener(listener)
        FileDropBus.addListener(dropListener)
        render(bus.current)
    }

    fun dispose() {
        bus.removeListener(listener)
        FileDropBus.removeListener(dropListener)
        disposeAnimations()
    }

    /**
     * Hands a desktop drop to the animation grid it landed on.
     *
     * A blueprint selection can show several belt grids, so the drop point decides between them.
     * When it misses every grid the drop still counts if only one is on screen — dropping a folder
     * onto the tree or the property list plainly means "import this into what I have selected".
     */
    private fun routeDrop(drop: FileDropBus.Drop) {
        if (currentAnimations.isEmpty()) return
        val stage = actor.stage ?: return
        val point = stage.screenToStageCoordinates(
            Vector2(drop.screenX.toFloat(), drop.screenY.toFloat()),
        )
        val panel = currentAnimations.firstOrNull { it.containsStagePoint(point.x, point.y) }
            ?: currentAnimations.singleOrNull()
            ?: return
        panel.onFilesDropped(drop.paths, point.x, point.y)
    }

    private val document get() = session.document
    private val assetsRoot get() = session.repository.rootPath

    private fun render(selection: AssetSelection?) {
        session.history.endEdit()
        content.clear()
        issuePanel.clear()
        disposeAnimations()
        currentSkinIssues = emptyList()
        if (selection == null) {
            content.add(VisLabel("No selection")).pad(8f)
            currentSelectionIssues = emptyList()
            republishIssues()
            return
        }
        val bundle = buildEditors(selection)
        if (bundle == null) {
            content.add(VisLabel("Unsupported selection")).pad(8f)
            currentSelectionIssues = emptyList()
            republishIssues()
            return
        }
        content.add(VisLabel(titleFor(selection))).colspan(2).left().pad(6f).row()
        val onChangeWithValidation = {
            bundle.onChange()
            // A typed textId brings its translations with it.
            appendLocalizable(selection) { refreshIssues(selection) }
            refreshIssues(selection)
            refreshPreview(selection)
        }
        for (editor in bundle.editors) {
            when {
                editor is StringEditor && editor.fieldName == "id" -> {
                    content.add(VisLabel("id")).left().pad(4f)
                    content.add(rootIdActor(selection, editor.value)).growX().pad(4f).row()
                }
                editor.spansRow() -> {
                    content.add(VisLabel(editor.fieldName)).colspan(2).left().pad(4f).row()
                    content.add(actorFor(editor, onChangeWithValidation)).colspan(2).growX().pad(4f).row()
                }
                else -> {
                    content.add(VisLabel(editor.fieldName)).left().pad(4f)
                    content.add(actorFor(editor, onChangeWithValidation)).growX().pad(4f).row()
                }
            }
        }
        // Translations are not part of the form: committing it here could add a second history step.
        content.add(localizable).colspan(2).growX().left().row()
        appendLocalizable(selection) { refreshIssues(selection) }
        appendAnimations(selection)
        appendSceneryPreview(selection)
        refreshIssues(selection)
    }

    private fun appendSceneryPreview(selection: AssetSelection) {
        if (selection !is AssetSelection.Blueprint) return
        val preview = SceneryPreviewActor(assetsRoot)
        currentPreview = preview
        refreshPreview(selection)
        content.add(VisLabel("Scenery preview")).colspan(2).left().pad(6f).row()
        content.add(preview).colspan(2).left().pad(4f).row()
    }

    private fun refreshPreview(selection: AssetSelection) {
        val preview = currentPreview ?: return
        val blueprint = (selection as? AssetSelection.Blueprint)?.let { findBlueprint(it.shopAssetPath) } ?: return
        preview.show(blueprint, document.sceneryContent())
    }

    private fun appendLocalizable(selection: AssetSelection, onChange: () -> Unit) {
        localizable.clear()
        val category = categoryFor(selection) ?: return
        val assetId = idFor(selection) ?: return
        val keys = TranslationStore.keysForCategory(category)
        if (keys.isEmpty()) return
        localizable.add(VisLabel("Localizable")).colspan(2).left().pad(6f).row()
        for (messageKey in keys) {
            val editor = LocalizableEditor(messageKey, category, assetId)
            localizable.add(VisLabel(editor.fieldName)).left().pad(4f)
            localizable.add(localizableActor(editor, onChange)).growX().pad(4f).row()
        }
    }

    private fun categoryFor(selection: AssetSelection): String? = when (selection) {
        is AssetSelection.Product -> "products"
        is AssetSelection.Worker -> "workers"
        is AssetSelection.Machine -> "machines"
        is AssetSelection.Level -> "levels"
        is AssetSelection.Blueprint -> null
        is AssetSelection.Scenery -> null
        is AssetSelection.MapElement -> CatalogMessageKey.MAP_TEXT.category
        is AssetSelection.Encounter -> null
        is AssetSelection.NamedCondition -> null
        AssetSelection.MapRoot -> null
    }

    private fun idFor(selection: AssetSelection): String? = when (selection) {
        is AssetSelection.Product -> selection.id
        is AssetSelection.Worker -> selection.id
        is AssetSelection.Machine -> selection.id
        is AssetSelection.Level -> selection.id
        is AssetSelection.Blueprint -> document.blueprints[selection.shopAssetPath]?.id
        is AssetSelection.Scenery -> selection.id
        // Map texts are filed under a route's or prop's textId, not under the element's own id.
        is AssetSelection.MapElement -> textIdOf(selection)
        is AssetSelection.Encounter -> null
        is AssetSelection.NamedCondition -> null
        AssetSelection.MapRoot -> null
    }

    private fun textIdOf(selection: AssetSelection.MapElement): String? = when (selection.kind) {
        MapElementKind.ROUTE -> RouteCollection.find(document, selection.id)?.textId
        MapElementKind.PROP -> PropCollection.find(document, selection.id)?.textId
        else -> null
    }

    private fun rootIdActor(selection: AssetSelection, currentId: String): VisTable {
        val table = VisTable().apply { left() }
        val readonly = VisTextField(currentId).apply { isDisabled = true }
        table.add(readonly).growX().pad(2f)
        val rename = VisTextButton("Rename…").apply {
            addListener(object : ChangeListener() {
                override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                    val stage = this@Inspector.actor.stage ?: return
                    com.faultory.editor.ui.dialogs.RenameDialog(
                        title = "Rename",
                        prompt = "New id (cascades through references)",
                        initialValue = currentId,
                        onConfirm = { newId ->
                            when (val result = session.rename(selection, newId)) {
                                is com.faultory.editor.model.RenameResult.Success ->
                                    SelectionBus.select(result.newSelection)
                                is com.faultory.editor.model.RenameResult.Collision ->
                                    com.faultory.editor.ui.dialogs.ConfirmDialog.info(stage, "Rename failed", result.message)
                                is com.faultory.editor.model.RenameResult.NotFound ->
                                    com.faultory.editor.ui.dialogs.ConfirmDialog.info(stage, "Rename failed", result.message)
                                is com.faultory.editor.model.RenameResult.InvalidId ->
                                    com.faultory.editor.ui.dialogs.ConfirmDialog.info(stage, "Rename failed", result.message)
                            }
                        },
                    ).showOn(stage)
                }
            })
        }
        table.add(rename).pad(2f)
        return table
    }

    private fun localizableActor(editor: LocalizableEditor, onChange: () -> Unit): VisTable {
        val table = VisTable()
        val button = VisTextButton("Edit translations…")
        button.addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                val stage = this@Inspector.actor.stage ?: return
                TranslationsDialog(
                    title = "Translations",
                    messageKey = editor.messageKey,
                    category = editor.category,
                    assetId = editor.assetId,
                    translations = document.translations,
                    onConfirm = { values -> if (translate(editor, values)) onChange() },
                ).showOn(stage)
            }
        })
        table.left().add(button).left()
        return table
    }

    /** One history step for all the locales a translations dialog confirms. */
    private fun translate(editor: LocalizableEditor, values: Map<Locale, String>): Boolean = session.edit { current ->
        val translations = values.entries.fold(current.translations) { translations, (locale, value) ->
            translations.withValue(editor.messageKey, editor.category, editor.assetId, locale, value)
        }
        current.copy(translations = translations)
    }

    private fun appendAnimations(selection: AssetSelection) {
        val targets = AnimationTargets.forSelection(
            selection = selection,
            catalog = document.shopCatalog,
            blueprints = document.blueprints,
            interactions = session.repository.interactionCatalog,
            scenery = document.sceneryContent(),
            map = document.factoryMap,
        )

        val skinIssues = mutableMapOf<String, List<com.faultory.editor.validation.ValidationIssue>>()
        targets.forEach { target ->
            content.add(VisLabel(target.heading)).colspan(2).left().pad(6f).row()
            val panel = AnimationsPanel(
                assetsRoot = assetsRoot,
                skinId = target.skinId,
                actions = target.actions,
                stageProvider = { actor.stage },
                onValidationIssues = { issues ->
                    skinIssues[target.skinId] = issues
                    currentSkinIssues = skinIssues.values.flatten()
                    republishIssues()
                },
            )
            currentAnimations += panel
            content.add(panel.actor).colspan(2).growX().left().pad(4f).row()
        }
    }

    private fun disposeAnimations() {
        currentAnimations.forEach(AnimationsPanel::dispose)
        currentAnimations.clear()
        currentPreview?.dispose()
        currentPreview = null
    }

    private fun applyFix(fix: IssueFix) {
        when (fix) {
            is IssueFix.ProposeBeltRoute -> proposeBeltRoute(fix)
        }
    }

    private fun proposeBeltRoute(fix: IssueFix.ProposeBeltRoute) {
        val message = when (val route = session.proposeBelt(fix.fromLevelId, fix.toLevelId)) {
            is BeltRoute.Found -> {
                val belt = document.factoryMap.belts.last()
                SelectionBus.select(BeltCollection.selectionOf(belt.id))
                return
            }
            is BeltRoute.Unplaced -> "Level '${route.levelId}' has no building, so no belt can reach it."
            BeltRoute.NoRoute -> "No route from '${fix.fromLevelId}' to '${fix.toLevelId}' is free of " +
                "buildings and belts."
        }
        val stage = actor.stage ?: return
        com.faultory.editor.ui.dialogs.ConfirmDialog.info(stage, "Propose route", message)
    }

    private fun republishIssues() {
        val combined = currentSelectionIssues + currentSkinIssues
        issuePanel.show(combined)
        publishIssues(combined)
    }

    private fun refreshIssues(selection: AssetSelection) {
        val context = com.faultory.editor.validation.ValidationContext(document, assetsRoot, selection)
        currentSelectionIssues = com.faultory.editor.validation.ValidatorRegistry.validate(selection, context)
        republishIssues()
    }

    private fun publishIssues(issues: List<com.faultory.editor.validation.ValidationIssue>) {
        currentIssues = issues
        validationListeners.toList().forEach { it(issues) }
    }

    private data class EditorsBundle(
        val editors: List<PropertyEditor>,
        val onChange: () -> Unit,
    )

    private fun buildEditors(selection: AssetSelection): EditorsBundle? = when (selection) {
        is AssetSelection.Product -> bundleFor(findProduct(selection.id), ProductDefinition.serializer()) {
            session.update(ProductCollection, selection.id, it)
        }
        is AssetSelection.Worker -> bundleFor(
            instance = findWorker(selection.id),
            serializer = WorkerProfile.serializer(),
            customize = { editors, original ->
                // Role profiles get a hand-written editor: one checkbox slot per role.
                val rolesArray = original["roleProfiles"] as? JsonArray ?: JsonArray(emptyList())
                val rolesEditor = WorkerRoleProfilesEditor(initialProfiles = rolesArray)
                editors.map { if (it.fieldName == "roleProfiles") rolesEditor else it }
            },
        ) { session.update(WorkerCollection, selection.id, it) }
        is AssetSelection.Machine -> bundleFor(findMachine(selection.id), MachineSpec.serializer()) {
            session.update(MachineCollection, selection.id, it)
        }
        is AssetSelection.Level -> bundleFor(findLevel(selection.id), LevelDefinition.serializer()) {
            session.updateLevel(selection.id, it)
        }
        is AssetSelection.Blueprint -> bundleFor(findBlueprint(selection.shopAssetPath), ShopBlueprint.serializer()) {
            session.updateBlueprint(selection.shopAssetPath, it)
        }
        is AssetSelection.Scenery -> sceneryBundle(selection.kind.collection, selection.id)
        is AssetSelection.MapElement -> mapElementBundle(selection.kind.collection, selection.id)
        is AssetSelection.Encounter -> plotBundle(EncounterCollection, selection.id)
        is AssetSelection.NamedCondition -> plotBundle(NamedConditionCollection, selection.id)
        AssetSelection.MapRoot -> bundleFor(
            instance = document.factoryMap,
            serializer = FactoryMap.serializer(),
            // The lists have their own tree entries.
            customize = { editors, _ -> editors.filterNot { it.fieldName in MAP_LIST_FIELDS } },
        ) { updated -> session.edit { it.copy(factoryMap = updated) } }
    }

    private fun <T : Any> mapElementBundle(collection: MapCollection<T>, id: String): EditorsBundle? =
        bundleFor(collection.find(document, id), collection.serializer) {
            session.update(collection, id, it)
        }

    private fun <T : Any> plotBundle(collection: PlotCollection<T>, id: String): EditorsBundle? =
        bundleFor(collection.find(document, id), collection.serializer) {
            session.update(collection, id, it)
        }

    private fun <T : Any> sceneryBundle(collection: SceneryCollection<T>, id: String): EditorsBundle? =
        bundleFor(collection.find(document, id), collection.serializer) {
            session.update(collection, id, it)
        }

    /**
     * The one way every selection becomes a form: reflect [instance] into editors (optionally
     * swapping some out in [customize]), and on every change fold them back over the original
     * JSON - so fields the form cannot show survive - and hand the decoded result to [commit].
     */
    private fun <T : Any> bundleFor(
        instance: T?,
        serializer: KSerializer<T>,
        customize: (List<PropertyEditor>, JsonObject) -> List<PropertyEditor> = { editors, _ -> editors },
        commit: (T) -> Unit,
    ): EditorsBundle? {
        if (instance == null) return null
        val original = EditorJson.instance.encodeToJsonElement(serializer, instance).jsonObject
        val editors = customize(ReflectionForm.editorsFor(serializer, instance), original)
        return EditorsBundle(editors) {
            commit(EditorJson.instance.decodeFromJsonElement(serializer, EditorCommitter.commit(editors, original)))
        }
    }

    private fun findProduct(id: String): ProductDefinition? =
        document.shopCatalog.products.firstOrNull { it.id == id }

    private fun findWorker(id: String): WorkerProfile? =
        document.shopCatalog.workers.firstOrNull { it.id == id }

    private fun findMachine(id: String): MachineSpec? =
        document.shopCatalog.machines.firstOrNull { it.id == id }

    private fun findLevel(id: String): LevelDefinition? =
        document.levelCatalog.levels.firstOrNull { it.id == id }

    private fun findBlueprint(path: String): ShopBlueprint? = document.blueprints[path]

    private fun titleFor(selection: AssetSelection): String = when (selection) {
        is AssetSelection.Product -> "Product: ${selection.id}"
        is AssetSelection.Worker -> "Worker: ${selection.id}"
        is AssetSelection.Machine -> "Machine: ${selection.id}"
        is AssetSelection.Level -> "Level: ${selection.id}"
        is AssetSelection.Blueprint -> "Blueprint: ${selection.shopAssetPath}"
        is AssetSelection.Scenery -> "${selection.kind.label.replaceFirstChar(Char::uppercase)}: ${selection.id}"
        is AssetSelection.MapElement -> "${selection.kind.label.replaceFirstChar(Char::uppercase)}: ${selection.id}"
        is AssetSelection.Encounter -> "Encounter: ${selection.id}"
        is AssetSelection.NamedCondition -> "Named condition: ${selection.id}"
        AssetSelection.MapRoot -> "Factory map"
    }

    private fun PropertyEditor.spansRow(): Boolean = this is WorkerRoleProfilesEditor ||
        this is ClassListEditor || this is SealedEditor || this is SealedListEditor

    private fun actorFor(editor: PropertyEditor, onChange: () -> Unit): com.badlogic.gdx.scenes.scene2d.Actor {
        return when (editor) {
            is StringEditor -> typingField(editor.value, onChange) { text ->
                (text != editor.value).also { if (it) editor.value = text }
            }
            is IntEditor -> typingField(editor.value.toString(), onChange) { text ->
                val parsed = text.toIntOrNull()
                (parsed != null && parsed != editor.value).also { if (it) editor.value = parsed!! }
            }
            is LongEditor -> typingField(editor.value.toString(), onChange) { text ->
                val parsed = text.toLongOrNull()
                (parsed != null && parsed != editor.value).also { if (it) editor.value = parsed!! }
            }
            is FloatEditor -> typingField(editor.value.toString(), onChange) { text ->
                val parsed = text.toFloatOrNull()
                (parsed != null && parsed != editor.value).also { if (it) editor.value = parsed!! }
            }
            is BooleanEditor -> VisCheckBox(null).apply {
                isChecked = editor.value
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                        if (editor.value == isChecked) return
                        editor.value = isChecked
                        onChange()
                    }
                })
            }
            is EnumEditor -> VisSelectBox<String>().apply {
                items = GdxArray(editor.options.toTypedArray())
                selected = editor.value.takeIf { it in editor.options } ?: editor.options.firstOrNull() ?: ""
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                        val choice = selected ?: return
                        if (editor.value == choice) return
                        editor.value = choice
                        onChange()
                    }
                })
            }
            is NullableEditor -> VisTable().apply { nullableEditorActor(this, editor, onChange) }
            is ClassEditor -> VisTable().apply {
                top().left()
                for (child in editor.children) {
                    add(VisLabel(child.fieldName)).left().pad(2f)
                    add(actorFor(child, onChange)).growX().pad(2f).row()
                }
            }
            is StringListEditor -> VisTable().apply { stringListActor(this, editor, onChange) }
            is OptionalEditor -> optionalActor(editor, onChange)
            is IdReferenceEditor -> idReferenceActor(editor, onChange)
            is IdReferenceListEditor -> VisTable().apply { idReferenceListActor(this, editor, onChange) }
            is ClassListEditor -> VisTable().apply { classListActor(this, editor, onChange) }
            is WorkerRoleProfilesEditor -> VisTable().apply { workerRoleProfilesActor(this, editor, onChange) }
            is LocalizableEditor -> localizableActor(editor, onChange)
            is DateEditor -> typingField(editor.value, onChange) { editor.apply(it) }
            is SealedEditor -> VisTable().apply { sealedActor(this, editor, onChange) }
            is SealedListEditor -> VisTable().apply { sealedListActor(this, editor, onChange) }
        }
    }

    private fun optionalActor(editor: OptionalEditor, onChange: () -> Unit): com.badlogic.gdx.scenes.scene2d.Actor {
        val options = editor.options
            ?: return typingField(editor.value.orEmpty(), onChange) { editor.apply(it) }
        return VisSelectBox<String>().apply {
            items = GdxArray((listOf(NONE_OPTION) + options).toTypedArray())
            selected = editor.value?.takeIf { it in options } ?: NONE_OPTION
            addListener(object : ChangeListener() {
                override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                    val choice = selected ?: return
                    if (editor.apply(if (choice == NONE_OPTION) "" else choice)) onChange()
                }
            })
        }
    }

    /**
     * A text field whose typing is one history step until the focus leaves it. [apply] takes the text
     * into the editor and returns whether that changed anything.
     */
    private fun typingField(initial: String, onChange: () -> Unit, apply: (String) -> Boolean): VisTextField {
        val field = VisTextField(initial)
        field.addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                if (apply(field.text)) session.history.continuing(field) { onChange() }
            }
        })
        field.addListener(object : FocusListener() {
            override fun keyboardFocusChanged(
                event: FocusEvent?,
                actor: com.badlogic.gdx.scenes.scene2d.Actor?,
                focused: Boolean,
            ) {
                if (!focused) session.history.endEdit()
            }
        })
        return field
    }

    private fun classListActor(table: VisTable, editor: ClassListEditor, onChange: () -> Unit) {
        fun rebuild() {
            table.clear()
            table.top().left()
            editor.items.forEachIndexed { index, item ->
                val itemTable = VisTable().apply { top().left() }
                for (child in item.editors) {
                    itemTable.add(VisLabel(child.fieldName)).left().pad(2f)
                    itemTable.add(actorFor(child, onChange)).growX().pad(2f).row()
                }
                table.add(VisLabel("[$index]")).left().top().pad(2f)
                table.add(itemTable).growX().pad(2f)
                val controls = VisTable()
                controls.add(VisTextButton("↑").apply {
                    isDisabled = index == 0
                    addListener(object : ChangeListener() {
                        override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                            editor.move(index, index - 1)
                            onChange()
                            rebuild()
                        }
                    })
                }).pad(2f)
                controls.add(VisTextButton("↓").apply {
                    isDisabled = index == editor.items.lastIndex
                    addListener(object : ChangeListener() {
                        override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                            editor.move(index, index + 1)
                            onChange()
                            rebuild()
                        }
                    })
                }).pad(2f)
                controls.add(VisTextButton("-").apply {
                    addListener(object : ChangeListener() {
                        override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                            editor.removeAt(index)
                            onChange()
                            rebuild()
                        }
                    })
                }).pad(2f)
                table.add(controls).top().pad(2f).row()
            }
            table.add(VisTextButton("+ add").apply {
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                        editor.add()
                        onChange()
                        rebuild()
                    }
                })
            }).colspan(3).left().pad(2f).row()
        }
        rebuild()
    }

    /** The type box, and under it the fields of the chosen type. */
    private fun sealedActor(table: VisTable, editor: SealedEditor, onChange: () -> Unit) {
        fun rebuild() {
            table.clear()
            table.top().left()
            val select = VisSelectBox<String>().apply {
                items = GdxArray(editor.options.toTypedArray())
                selected = editor.type
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                        val choice = selected ?: return
                        if (!editor.select(choice)) return
                        onChange()
                        rebuild()
                    }
                })
            }
            table.add(select).colspan(2).left().pad(2f).row()
            for (child in editor.children) {
                if (child.spansRow()) {
                    table.add(VisLabel(child.fieldName)).colspan(2).left().pad(2f).row()
                    table.add(actorFor(child, onChange)).colspan(2).growX().padLeft(NESTED_INDENT).row()
                } else {
                    table.add(VisLabel(child.fieldName)).left().pad(2f)
                    table.add(actorFor(child, onChange)).growX().pad(2f).row()
                }
            }
        }
        rebuild()
    }

    private fun sealedListActor(table: VisTable, editor: SealedListEditor, onChange: () -> Unit) {
        fun rebuild() {
            table.clear()
            table.top().left()
            fun button(text: String, enabled: Boolean, change: () -> Unit) = VisTextButton(text).apply {
                isDisabled = !enabled
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                        change()
                        onChange()
                        rebuild()
                    }
                })
            }
            editor.items.forEachIndexed { index, item ->
                table.add(VisLabel("[$index]")).left().top().pad(2f)
                table.add(actorFor(item, onChange)).growX().pad(2f)
                val controls = VisTable()
                controls.add(button("\u2191", index > 0) { editor.move(index, index - 1) }).pad(2f)
                controls.add(button("\u2193", index < editor.items.lastIndex) { editor.move(index, index + 1) })
                    .pad(2f)
                controls.add(button("-", true) { editor.removeAt(index) }).pad(2f)
                table.add(controls).top().pad(2f).row()
            }
            table.add(button("+ add", true) { editor.add() }).colspan(3).left().pad(2f).row()
        }
        rebuild()
    }

    private fun workerRoleProfilesActor(table: VisTable, editor: WorkerRoleProfilesEditor, onChange: () -> Unit) {
        fun rebuild() {
            table.clear()
            table.top().left()
            for (slot in editor.slots) {
                val checkbox = VisCheckBox(slot.role.name).apply {
                    isChecked = slot.enabled
                    addListener(object : ChangeListener() {
                        override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                            if (slot.enabled == isChecked) return
                            editor.setEnabled(slot.role, isChecked)
                            onChange()
                            rebuild()
                        }
                    })
                }
                table.add(checkbox).left().pad(4f).colspan(2).row()
                if (slot.enabled) {
                    val sub = VisTable().apply { top().left() }
                    for (child in slot.editors) {
                        if (child.fieldName == "role") continue
                        sub.add(VisLabel(child.fieldName)).left().pad(2f)
                        sub.add(actorFor(child, onChange)).growX().pad(2f).row()
                    }
                    val resetButton = VisTextButton("Reset to template").apply {
                        addListener(object : ChangeListener() {
                            override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                                editor.resetToTemplate(slot.role)
                                onChange()
                                rebuild()
                            }
                        })
                    }
                    sub.add(resetButton).left().colspan(2).pad(4f).row()
                    table.add().pad(2f)
                    table.add(sub).growX().pad(4f).row()
                }
            }
        }
        rebuild()
    }

    private fun idsFor(catalogType: CatalogType): List<String> {
        return when (catalogType) {
            CatalogType.PRODUCT -> document.shopCatalog.products.map { it.id }
            CatalogType.WORKER -> document.shopCatalog.workers.map { it.id }
            CatalogType.MACHINE -> document.shopCatalog.machines.map { it.id }
            CatalogType.UPGRADE_TARGET -> idsFor(CatalogType.WORKER) + idsFor(CatalogType.MACHINE)
            CatalogType.LEVEL -> document.levelCatalog.levels.map { it.id }
            CatalogType.TERRAIN -> SceneryKind.TERRAIN.collection.ids(document)
            CatalogType.TILE -> SceneryKind.TILE.collection.ids(document)
            CatalogType.WALL -> SceneryKind.WALL.collection.ids(document)
            CatalogType.STYLE -> SceneryKind.STYLE.collection.ids(document)
            CatalogType.ACTOR -> ActorCollection.ids(document)
            CatalogType.MEETING -> MeetingCollection.ids(document)
            CatalogType.ENCOUNTER -> EncounterCollection.ids(document)
            CatalogType.CONDITION -> NamedConditionCollection.ids(document)
        }
    }

    private fun idReferenceActor(
        editor: IdReferenceEditor,
        onChange: () -> Unit,
    ): com.badlogic.gdx.scenes.scene2d.Actor {
        val catalogIds = idsFor(editor.catalogType)
        val options = buildList {
            if (editor.isNullable || editor.value.isEmpty()) add(NONE_OPTION)
            addAll(catalogIds)
            if (editor.value.isNotEmpty() && editor.value !in catalogIds) add(editor.value)
        }
        val select = VisSelectBox<String>()
        select.items = GdxArray(options.toTypedArray())
        select.selected = editor.value.ifEmpty { NONE_OPTION }
        select.addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                val selected = select.selected ?: return
                val newValue = if (selected == NONE_OPTION) "" else selected
                if (editor.value == newValue) return
                editor.value = newValue
                onChange()
            }
        })
        return select
    }

    private fun idReferenceListActor(
        table: VisTable,
        editor: IdReferenceListEditor,
        onChange: () -> Unit,
    ) {
        val catalogIds = idsFor(editor.catalogType)
        fun rebuild() {
            table.clear()
            table.top().left()
            editor.values.forEachIndexed { index, value ->
                val options = buildList {
                    addAll(catalogIds)
                    if (value.isNotEmpty() && value !in catalogIds) add(value)
                }
                val select = VisSelectBox<String>().apply {
                    items = GdxArray(options.toTypedArray())
                    selected = if (value.isNotEmpty()) value else options.firstOrNull() ?: ""
                    addListener(object : ChangeListener() {
                        override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                            val choice = selected ?: return
                            if (editor.values[index] == choice) return
                            editor.values[index] = choice
                            onChange()
                        }
                    })
                }
                val up = VisTextButton("\u2191").apply {
                    isDisabled = index == 0
                    addListener(object : ChangeListener() {
                        override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                            editor.move(index, index - 1)
                            onChange()
                            rebuild()
                        }
                    })
                }
                val down = VisTextButton("\u2193").apply {
                    isDisabled = index == editor.values.lastIndex
                    addListener(object : ChangeListener() {
                        override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                            editor.move(index, index + 1)
                            onChange()
                            rebuild()
                        }
                    })
                }
                val remove = VisTextButton("-").apply {
                    addListener(object : ChangeListener() {
                        override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                            editor.removeAt(index)
                            onChange()
                            rebuild()
                        }
                    })
                }
                table.add(select).growX().pad(2f)
                table.add(up).pad(2f)
                table.add(down).pad(2f)
                table.add(remove).pad(2f).row()
            }
            val addButton = VisTextButton("+ add").apply {
                isDisabled = catalogIds.isEmpty()
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                        editor.add(catalogIds.firstOrNull() ?: "")
                        onChange()
                        rebuild()
                    }
                })
            }
            table.add(addButton).colspan(4).left().pad(2f).row()
        }
        rebuild()
    }

    companion object {
        private const val NONE_OPTION = "(none)"
        private const val NESTED_INDENT = 16f
        internal val MAP_LIST_FIELDS = setOf("buildings", "belts", "actors", "routes", "meetings", "props")
    }

    private fun nullableEditorActor(table: VisTable, editor: NullableEditor, onChange: () -> Unit) {
        fun rebuild() {
            table.clear()
            table.top().left()
            if (editor.isNull) {
                val nullField = VisTextField("null").apply { isDisabled = true }
                table.add(nullField).growX().pad(2f)
                if (editor.canInflate) {
                    val setButton = VisTextButton("Set").apply {
                        addListener(object : ChangeListener() {
                            override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                                editor.inflate()
                                onChange()
                                rebuild()
                            }
                        })
                    }
                    table.add(setButton).pad(2f).row()
                } else {
                    table.row()
                }
            } else {
                val sub = VisTable().apply { top().left() }
                for (child in editor.children) {
                    sub.add(VisLabel(child.fieldName)).left().pad(2f)
                    sub.add(actorFor(child, onChange)).growX().pad(2f).row()
                }
                table.add(sub).growX().pad(2f).row()
            }
        }
        rebuild()
    }

    private fun stringListActor(table: VisTable, editor: StringListEditor, onChange: () -> Unit) {
        fun rebuild() {
            table.clear()
            table.top().left()
            editor.values.forEachIndexed { index, value ->
                val field = typingField(value, onChange) { text ->
                    (text != editor.values[index]).also { if (it) editor.values[index] = text }
                }
                val up = VisTextButton("\u2191").apply {
                    isDisabled = index == 0
                    addListener(object : ChangeListener() {
                        override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                            editor.move(index, index - 1)
                            onChange()
                            rebuild()
                        }
                    })
                }
                val down = VisTextButton("\u2193").apply {
                    isDisabled = index == editor.values.lastIndex
                    addListener(object : ChangeListener() {
                        override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                            editor.move(index, index + 1)
                            onChange()
                            rebuild()
                        }
                    })
                }
                val remove = VisTextButton("-").apply {
                    addListener(object : ChangeListener() {
                        override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                            editor.removeAt(index)
                            onChange()
                            rebuild()
                        }
                    })
                }
                table.add(field).growX().pad(2f)
                table.add(up).pad(2f)
                table.add(down).pad(2f)
                table.add(remove).pad(2f).row()
            }
            val addButton = VisTextButton("+ add").apply {
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                        editor.add("")
                        onChange()
                        rebuild()
                    }
                })
            }
            table.add(addButton).colspan(4).left().pad(2f).row()
        }
        rebuild()
    }
}
