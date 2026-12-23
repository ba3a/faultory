package com.faultory.editor.model

import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.EncounterDefinition
import com.faultory.core.encounters.EncounterEffect
import com.faultory.core.encounters.NamedCondition
import com.faultory.editor.ui.tree.AssetSelection
import kotlinx.serialization.KSerializer

/** A flat catalog of the plot: the encounters or the named conditions. */
abstract class PlotCollection<T : Any>(label: String, pluralLabel: String, val serializer: KSerializer<T>) :
    CatalogCollection<T>(label, pluralLabel)

object EncounterCollection :
    PlotCollection<EncounterDefinition>("encounter", "Encounters", EncounterDefinition.serializer()) {
    override fun entries(document: EditorDocument) = document.encounterCatalog.encounters

    override fun store(document: EditorDocument, entries: List<EncounterDefinition>) =
        document.copy(encounterCatalog = document.encounterCatalog.copy(encounters = entries))

    override fun idOf(entry: EncounterDefinition) = entry.id

    override fun withId(entry: EncounterDefinition, id: String) = entry.copy(id = id)

    /** It never fires until it is given a condition. */
    override fun blank(document: EditorDocument, id: String) =
        EncounterDefinition(id, Condition.Never, EncounterEffect.MarkTriggered)

    override fun selectionOf(id: String): AssetSelection = AssetSelection.Encounter(id)
}

object NamedConditionCollection :
    PlotCollection<NamedCondition>("named condition", "Named conditions", NamedCondition.serializer()) {
    override fun entries(document: EditorDocument) = document.conditionLibrary.namedConditions

    override fun store(document: EditorDocument, entries: List<NamedCondition>) =
        document.copy(conditionLibrary = document.conditionLibrary.copy(namedConditions = entries))

    override fun idOf(entry: NamedCondition) = entry.id

    override fun withId(entry: NamedCondition, id: String) = entry.copy(id = id)

    override fun blank(document: EditorDocument, id: String) = NamedCondition(id, Condition.Always)

    override fun selectionOf(id: String): AssetSelection = AssetSelection.NamedCondition(id)
}
