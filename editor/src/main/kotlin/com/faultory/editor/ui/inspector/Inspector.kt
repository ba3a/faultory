package com.faultory.editor.ui.inspector

import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.UiMessageKey
import com.faultory.editor.i18n.InterfaceTextsPage
import com.faultory.editor.i18n.TranslationStore
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.BeltCollection
import com.faultory.editor.model.BeltRoute
import com.faultory.editor.validation.IssueFix
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.model.PropCollection
import com.faultory.editor.model.RouteCollection
import com.faultory.editor.ui.dialogs.TranslationsDialog
import com.faultory.editor.ui.inspector.animations.AnimationTargets
import com.faultory.editor.ui.inspector.animations.AnimationTarget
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
    private val animations = VisTable().apply { top().left() }
    private var shownTargets: List<AnimationTarget> = emptyList()
    private var currentSelectionIssues: List<com.faultory.editor.validation.ValidationIssue> = emptyList()
    private var currentSkinIssues: List<com.faultory.editor.validation.ValidationIssue> = emptyList()
    private val formState = FormState()
    private var shownSelection: AssetSelection? = null
    private var shownForm: FormObject? = null
    private val colorFields = ColorFields()
    private val themePanel = ThemePanel(session) { render(shownSelection) }
    private val pickers = PickerActors(
        choices = { ReferenceChoices(document) },
        values = ::formValues,
        typingField = ::typingField,
    )
    private val forms = SelectionForms(session, formState)
    private val hold = FormHold(formState, { actor.stage }, ::discardInvalid)

    /** Run when the author chooses to stay on a form that holds an invalid value. */
    var onStay: () -> Unit by hold::onStay

    init {
        actor.top().left()
        actor.add(scroll).grow().pad(4f).row()
        actor.add(issuePanel.actor).growX().pad(4f).row()
        bus.addListener(listener)
        bus.hold = hold
        FileDropBus.addListener(dropListener)
        render(bus.current)
    }

    fun dispose() {
        bus.removeListener(listener)
        bus.hold = null
        FileDropBus.removeListener(dropListener)
        disposeAnimations()
        colorFields.dispose()
        themePanel.dispose()
    }

    /** Drops what the form holds that the document did not take, and shows the document again. */
    fun discardInvalid() {
        if (formState.isInvalid) render(shownSelection)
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
        colorFields.close()
        formState.clear()
        pickers.forget()
        shownSelection = selection
        shownForm = null
        currentSkinIssues = emptyList()
        if (selection == null) {
            content.add(VisLabel("No selection")).pad(8f)
            currentSelectionIssues = emptyList()
            republishIssues()
            return
        }
        if (selection is AssetSelection.InterfaceTexts) {
            appendInterfaceTexts(selection)
            return
        }
        val bundle = forms.build(selection)
        if (bundle == null) {
            content.add(VisLabel("Unsupported selection")).pad(8f)
            currentSelectionIssues = emptyList()
            republishIssues()
            return
        }
        content.add(VisLabel(titleFor(selection))).colspan(2).left().pad(6f).row()
        shownForm = bundle.form
        val onChangeWithValidation = {
            bundle.onChange()
            pickers.refresh()
            // A typed textId brings its translations with it.
            appendLocalizable(selection) { refreshIssues(selection) }
            refreshTheme(selection)
            refreshIssues(selection)
        }
        for (editor in bundle.form.editors) {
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
        appendBelowForm(selection)
    }

    private fun appendBelowForm(selection: AssetSelection) {
        // Translations are not part of the form: committing it here could add a second history step.
        content.add(localizable).colspan(2).growX().left().row()
        appendLocalizable(selection) { refreshIssues(selection) }
        content.add(animations).colspan(2).growX().left().row()
        appendAnimations(selection)
        appendThemeSample(selection)
        refreshIssues(selection)
    }

    private fun refreshTheme(selection: AssetSelection) {
        if (selection != AssetSelection.InterfaceTheme) return
        themePanel.refresh()
        // A slot that names another skin needs another grid.
        if (animationTargets(selection) != shownTargets) appendAnimations(selection)
    }

    private fun appendThemeSample(selection: AssetSelection) {
        if (selection != AssetSelection.InterfaceTheme) return
        themePanel.refresh()
        content.add(themePanel.actor).colspan(2).growX().left().row()
    }

    /** A page in place of a form: one row per text, with a field for each language. */
    private fun appendInterfaceTexts(selection: AssetSelection.InterfaceTexts) {
        val page = VisTable().apply { top().left() }
        val languages = document.locales.languages
        page.add(VisLabel("key")).left().pad(4f)
        languages.forEach { page.add(VisLabel("${it.displayName} (${it.tag})")).left().pad(4f) }
        page.row()
        for (key in InterfaceTextsPage.keysOf(selection.group)) {
            page.add(VisLabel(key.path)).left().pad(4f)
            languages.forEach { page.add(interfaceTextField(selection, it.tag, key)).growX().pad(2f) }
            page.row()
        }
        content.add(VisLabel(titleFor(selection))).left().pad(6f).row()
        content.add(page).growX().left().row()
        refreshIssues(selection)
    }

    private fun interfaceTextField(
        selection: AssetSelection.InterfaceTexts,
        tag: String,
        key: UiMessageKey,
    ): VisTextField {
        var typed = InterfaceTextsPage.text(document, tag, key)
        val commit = {
            session.edit { InterfaceTextsPage.withText(it, tag, key, typed) }
            refreshIssues(selection)
        }
        return typingField(typed, commit) { text -> (text != typed).also { typed = text } }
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
        is AssetSelection.Costume -> CatalogMessageKey.COSTUME_DISPLAYNAME.category
        is AssetSelection.Hint -> CatalogMessageKey.HINT_TEXT.category
        is AssetSelection.Visitor, is AssetSelection.Interaction, AssetSelection.InteractionsRoot -> null
        is AssetSelection.InterfaceTexts, AssetSelection.TutorialRoot, AssetSelection.MapRoot,
        AssetSelection.InterfaceTheme, AssetSelection.Sounds, AssetSelection.Effects -> null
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
        is AssetSelection.Costume -> selection.id
        is AssetSelection.Hint -> selection.id
        is AssetSelection.Visitor, is AssetSelection.Interaction, AssetSelection.InteractionsRoot -> null
        is AssetSelection.InterfaceTexts, AssetSelection.TutorialRoot, AssetSelection.MapRoot,
        AssetSelection.InterfaceTheme, AssetSelection.Sounds, AssetSelection.Effects -> null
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
                    val dialog = com.faultory.editor.ui.dialogs.RenameDialog(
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
                    )
                    bus.leave { dialog.showOn(stage) }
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
                    document = document,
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

    private fun animationTargets(selection: AssetSelection): List<AnimationTarget> = AnimationTargets.forSelection(
        selection = selection,
        catalog = document.shopCatalog,
        blueprints = document.blueprints,
        interactions = document.interactionCatalog,
        scenery = document.sceneryContent(),
        map = document.factoryMap,
        theme = document.uiTheme,
        effects = document.effectCatalog,
    )

    private fun appendAnimations(selection: AssetSelection) {
        val targets = animationTargets(selection)
        disposeAnimations()
        animations.clear()
        shownTargets = targets
        currentSkinIssues = emptyList()

        val skinIssues = mutableMapOf<String, List<com.faultory.editor.validation.ValidationIssue>>()
        targets.forEach { target ->
            animations.add(VisLabel(target.heading)).left().pad(6f).row()
            val panel = AnimationsPanel(
                assetsRoot = assetsRoot,
                skinId = target.skinId,
                actions = target.actions,
                kind = target.kind,
                stageProvider = { actor.stage },
                onValidationIssues = { issues ->
                    skinIssues[target.skinId] = issues
                    currentSkinIssues = skinIssues.values.flatten()
                    if (selection == AssetSelection.InterfaceTheme) {
                        // New frames change the preview and what the insets may be.
                        themePanel.refresh()
                        refreshIssues(selection)
                    } else {
                        republishIssues()
                    }
                },
            )
            currentAnimations += panel
            animations.add(panel.actor).growX().left().pad(4f).row()
        }
    }

    private fun disposeAnimations() {
        currentAnimations.forEach(AnimationsPanel::dispose)
        currentAnimations.clear()
    }

    private fun applyFix(fix: IssueFix) {
        when (fix) {
            is IssueFix.ProposeBeltRoute -> bus.leave { proposeBeltRoute(fix) }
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
        val combined = formState.issues + currentSelectionIssues + currentSkinIssues
        issuePanel.show(combined)
        publishIssues(combined)
    }

    private fun refreshIssues(selection: AssetSelection) {
        val context = com.faultory.editor.validation.ValidationContext(
            document,
            assetsRoot,
            selection,
        )
        currentSelectionIssues = com.faultory.editor.validation.ValidatorRegistry.validate(selection, context)
        republishIssues()
    }

    private fun publishIssues(issues: List<com.faultory.editor.validation.ValidationIssue>) {
        currentIssues = issues
        validationListeners.toList().forEach { it(issues) }
    }

    private fun titleFor(selection: AssetSelection): String = listOfNotNull(
        selection.typeName.replaceFirstChar(Char::uppercase),
        selection.name,
    ).joinToString(": ")

    private fun PropertyEditor.spansRow(): Boolean = this is WorkerRoleProfilesEditor ||
        this is ClassListEditor || this is SealedEditor || this is SealedListEditor

    private fun actorFor(editor: PropertyEditor, onChange: () -> Unit): com.badlogic.gdx.scenes.scene2d.Actor {
        return when (editor) {
            is StringEditor -> {
                val field = parsedField(editor, editor.value, onChange)
                if (editor.isColor) pickable(field, onChange) { formState.type(editor, it) } else field
            }
            is IntEditor -> parsedField(editor, editor.value.toString(), onChange)
            is LongEditor -> parsedField(editor, editor.value.toString(), onChange)
            is FloatEditor -> parsedField(editor, editor.value.toString(), onChange)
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
            is IdReferenceEditor -> pickers.single(editor, onChange)
            is IdReferenceListEditor -> VisTable().apply { pickers.list(this, editor, onChange) }
            is ClassListEditor -> VisTable().apply { classListActor(this, editor, onChange) }
            is WorkerRoleProfilesEditor -> VisTable().apply { workerRoleProfilesActor(this, editor, onChange) }
            is LocalizableEditor -> localizableActor(editor, onChange)
            is DateEditor -> parsedField(editor, editor.value, onChange)
            is SealedEditor -> VisTable().apply { sealedActor(this, editor, onChange) }
            is SealedListEditor -> VisTable().apply { sealedListActor(this, editor, onChange) }
        }
    }

    private fun optionalActor(editor: OptionalEditor, onChange: () -> Unit): com.badlogic.gdx.scenes.scene2d.Actor {
        val options = editor.options
            ?: return parsedField(editor, editor.value.orEmpty(), onChange)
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

    /** A typing field of [editor]'s value, which keeps a text that does not parse. */
    private fun parsedField(editor: PropertyEditor, value: String, onChange: () -> Unit): VisTextField =
        typingField(formState.rejectedText(editor) ?: value, onChange) { formState.type(editor, it) }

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

    /** [field] with a swatch and a picker; one picking is one history step. */
    private fun pickable(field: VisTextField, onChange: () -> Unit, apply: (String) -> Unit): VisTable =
        colorFields.actorFor(field) { text ->
            session.history.endEdit()
            apply(text)
            onChange()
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

    /** The values around [editor] as the form holds them now; null when it no longer shows the field. */
    private fun formValues(editor: PropertyEditor): FormValues? {
        val selection = shownSelection ?: return null
        val root = shownForm ?: return null
        val local = root.objectOf(editor) ?: return null
        return FormValues(selection, root.json(), local.json())
    }

    companion object {
        private const val NONE_OPTION = SealedEditor.NONE
        private const val NESTED_INDENT = 16f
        internal val MAP_LIST_FIELDS = setOf("buildings", "belts", "actors", "routes", "meetings", "props")
    }

    private fun nullableEditorActor(table: VisTable, editor: NullableEditor, onChange: () -> Unit) {
        fun rebuild() {
            table.clear()
            table.top().left()
            fun button(text: String, change: () -> Unit) = VisTextButton(text).apply {
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                        change()
                        onChange()
                        rebuild()
                    }
                })
            }
            if (editor.isNull) {
                val nullField = VisTextField("null").apply { isDisabled = true }
                table.add(nullField).growX().pad(2f)
                table.add(button("Add", editor::inflate)).pad(2f).row()
            } else {
                val sub = VisTable().apply { top().left() }
                for (child in editor.children) {
                    sub.add(VisLabel(child.fieldName)).left().pad(2f)
                    sub.add(actorFor(child, onChange)).growX().pad(2f).row()
                }
                table.add(sub).growX().pad(2f)
                table.add(button("Clear", editor::clear)).top().pad(2f).row()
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
                val shown = if (editor.isColor) pickable(field, onChange) { editor.values[index] = it } else field
                table.add(shown).growX().pad(2f)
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
