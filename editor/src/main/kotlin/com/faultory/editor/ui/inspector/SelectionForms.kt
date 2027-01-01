package com.faultory.editor.ui.inspector

import com.faultory.core.audio.SoundCatalog
import com.faultory.core.content.CostumeDefinition
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.ProductDefinition
import com.faultory.core.content.VisitorDefinition
import com.faultory.core.content.WorkerProfile
import com.faultory.core.effects.EffectCatalog
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.graphics.InteractionCatalog
import com.faultory.core.graphics.InteractionDefinition
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.theme.UiTheme
import com.faultory.core.tutorial.HintCatalog
import com.faultory.core.tutorial.HintDefinition
import com.faultory.editor.model.CostumeCollection
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.EncounterCollection
import com.faultory.editor.model.HintCollection
import com.faultory.editor.model.InteractionCollection
import com.faultory.editor.model.MachineCollection
import com.faultory.editor.model.MapCollection
import com.faultory.editor.model.NamedConditionCollection
import com.faultory.editor.model.PlotCollection
import com.faultory.editor.model.ProductCollection
import com.faultory.editor.model.SceneryCollection
import com.faultory.editor.model.VisitorCollection
import com.faultory.editor.model.WorkerCollection
import com.faultory.editor.repository.EditorJson
import com.faultory.editor.ui.tree.AssetSelection
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** A form and what takes its changes into the document. */
data class EditorsBundle(
    val form: FormObject,
    val onChange: () -> Unit,
)

/** The form of each selection, which commits to the [session] through [formState]. */
class SelectionForms(
    private val session: EditorSession,
    private val formState: FormState,
) {
    private val document get() = session.document

    fun build(selection: AssetSelection): EditorsBundle? = when (selection) {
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
        is AssetSelection.Hint, is AssetSelection.Interaction, is AssetSelection.Visitor,
        is AssetSelection.Costume -> entryBundle(selection)
        is AssetSelection.InterfaceTexts, AssetSelection.MapRoot, AssetSelection.TutorialRoot,
        AssetSelection.InteractionsRoot, AssetSelection.InterfaceTheme, AssetSelection.Sounds,
        AssetSelection.Effects -> wholeBundle(selection)
    }

    /** A form of an entry of a catalog that has no family of its own. */
    private fun entryBundle(selection: AssetSelection): EditorsBundle? = when (selection) {
        is AssetSelection.Hint -> bundleFor(
            instance = HintCollection.find(document, selection.id),
            serializer = HintDefinition.serializer(),
        ) { session.update(HintCollection, selection.id, it) }
        is AssetSelection.Interaction -> bundleFor(
            instance = InteractionCollection.find(document, selection.id),
            serializer = InteractionDefinition.serializer(),
        ) { session.update(InteractionCollection, selection.id, it) }
        is AssetSelection.Visitor -> bundleFor(
            instance = VisitorCollection.find(document, selection.id),
            serializer = VisitorDefinition.serializer(),
        ) { session.update(VisitorCollection, selection.id, it) }
        is AssetSelection.Costume -> bundleFor(
            instance = CostumeCollection.find(document, selection.id),
            serializer = CostumeDefinition.serializer(),
        ) { session.update(CostumeCollection, selection.id, it) }
        else -> null
    }

    /** A form of one whole part of the document; its lists have their own tree entries. */
    private fun wholeBundle(selection: AssetSelection): EditorsBundle? = when (selection) {
        AssetSelection.MapRoot -> bundleFor(
            instance = document.factoryMap,
            serializer = FactoryMap.serializer(),
            customize = { editors, _ -> editors.filterNot { it.fieldName in Inspector.MAP_LIST_FIELDS } },
        ) { updated -> session.edit { it.copy(factoryMap = updated) } }
        AssetSelection.TutorialRoot -> bundleFor(
            instance = document.hintCatalog,
            serializer = HintCatalog.serializer(),
            customize = { editors, _ -> editors.filterNot { it.fieldName == "hints" } },
        ) { updated -> session.edit { it.copy(hintCatalog = updated) } }
        AssetSelection.InteractionsRoot -> bundleFor(
            instance = document.interactionCatalog,
            serializer = InteractionCatalog.serializer(),
            customize = { editors, _ -> editors.filterNot { it.fieldName == "interactions" } },
        ) { updated -> session.edit { it.copy(interactionCatalog = updated) } }
        AssetSelection.InterfaceTheme -> bundleFor(
            instance = document.uiTheme,
            serializer = UiTheme.serializer(),
        ) { updated -> session.edit { it.copy(uiTheme = updated) } }
        AssetSelection.Sounds -> bundleFor(
            instance = document.soundCatalog,
            serializer = SoundCatalog.serializer(),
        ) { updated -> session.edit { it.copy(soundCatalog = updated) } }
        AssetSelection.Effects -> bundleFor(
            instance = document.effectCatalog,
            serializer = EffectCatalog.serializer(),
        ) { updated -> session.edit { it.copy(effectCatalog = updated) } }
        // The interface texts have a page of their own, not a form.
        else -> null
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
        val form = FormObject(customize(ReflectionForm.editorsFor(serializer, instance), original), original)
        return EditorsBundle(form) { formState.submit(serializer, form, commit) }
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
}
