package com.faultory.editor.ui.inspector

import com.faultory.core.encounters.CounterCatalog
import com.faultory.core.encounters.CounterDimension
import com.faultory.core.encounters.CounterKeyParts
import com.faultory.core.encounters.EncounterEffect
import com.faultory.core.encounters.EventCounters
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.readableCounterKey
import com.faultory.core.graphics.SkinActionCatalog
import com.faultory.core.graphics.SpriteAction
import com.faultory.editor.model.ActorCollection
import com.faultory.editor.model.BuildingCollection
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.EncounterCollection
import com.faultory.editor.model.InteractionCollection
import com.faultory.editor.model.MapActions
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.model.MeetingCollection
import com.faultory.editor.model.NamedConditionCollection
import com.faultory.editor.model.PropCollection
import com.faultory.editor.model.RouteCollection
import com.faultory.editor.model.SceneryKind
import com.faultory.editor.model.VisitorCollection
import com.faultory.editor.ui.tree.AssetSelection
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The values around a reference field: what is selected, its form, and the object with the field. */
data class FormValues(
    val selection: AssetSelection,
    val root: JsonObject = JsonObject(emptyMap()),
    val local: JsonObject = root,
)

/** One entry of a picker. */
data class Choice(val value: String, val label: String)

/** What the reference fields of a form can name. */
class ReferenceChoices(private val document: EditorDocument) {

    /** The entries of a picker that holds [value]: an unknown one stays, and is marked. */
    fun choices(type: CatalogType, value: String, form: FormValues, withNone: Boolean): List<Choice> {
        val ids = ids(type, form)
        return buildList {
            if (withNone || value.isEmpty()) add(Choice("", NONE_LABEL))
            ids.forEach { add(Choice(it, it)) }
            if (value.isNotEmpty() && value !in ids) {
                add(Choice(value, if (isFreeText(type, value, form)) value else "$value (unknown)"))
            }
        }
    }

    /** Whether the field also takes a value that is in no list. */
    fun acceptsText(type: CatalogType, form: FormValues): Boolean {
        if (type == CatalogType.COUNTER_KEY) return true
        if (type != CatalogType.COUNTER_SUFFIX) return false
        val counter = EventCounters.find(form.local.text("counterName")) ?: return true
        return counter.breakdowns.flatten().any { it is CounterDimension.Text }
    }

    /** Whether [value] is a new counter key, or `<name>.<text>` of a breakdown that has no closed list. */
    fun isFreeText(type: CatalogType, value: String, form: FormValues): Boolean {
        if (type == CatalogType.COUNTER_KEY) return true
        if (type != CatalogType.COUNTER_SUFFIX) return false
        val breakdowns = EventCounters.find(form.local.text("counterName"))?.breakdowns.orEmpty()
        return breakdowns.mapNotNull { it.singleOrNull() as? CounterDimension.Text }.any {
            val head = "${it.name}."
            value.startsWith(head) && value.length > head.length
        }
    }

    fun ids(type: CatalogType, form: FormValues): List<String> = when (type) {
        CatalogType.ACTION -> actions(form)
        CatalogType.MEETING_ROLE -> meetingRoles(form.local.text("meetingId"))
        CatalogType.COUNTER_SUFFIX -> suffixes(form)
        CatalogType.DOOR -> document.blueprints[form.root.text("shopAssetPath")]?.doors.orEmpty().map { it.id }
        else -> catalogs.getValue(type)()
    }

    /** The lists that do not depend on the values around the field. */
    private val catalogs: Map<CatalogType, () -> List<String>> = mapOf(
        CatalogType.PRODUCT to { document.shopCatalog.products.map { it.id } },
        CatalogType.WORKER to { document.shopCatalog.workers.map { it.id } },
        CatalogType.MACHINE to { document.shopCatalog.machines.map { it.id } },
        CatalogType.VISITOR to { VisitorCollection.ids(document) },
        CatalogType.UPGRADE_TARGET to
            { (document.shopCatalog.workers.map { it.id } + document.shopCatalog.machines.map { it.id }) },
        CatalogType.LEVEL to ::levelIds,
        CatalogType.TERRAIN to { SceneryKind.TERRAIN.collection.ids(document) },
        CatalogType.TILE to { SceneryKind.TILE.collection.ids(document) },
        CatalogType.WALL to { SceneryKind.WALL.collection.ids(document) },
        CatalogType.STYLE to { SceneryKind.STYLE.collection.ids(document) },
        CatalogType.ACTOR to { ActorCollection.ids(document) },
        CatalogType.MEETING to { MeetingCollection.ids(document) },
        CatalogType.ENCOUNTER to { EncounterCollection.ids(document) },
        CatalogType.CONDITION to { NamedConditionCollection.ids(document) },
        CatalogType.BLUEPRINT to { document.blueprints.keys.sorted() },
        CatalogType.COUNTER_NAME to
            { (EventCounters.all.map { it.counterName } + writtenCounters().map { it.counterName }).distinct() },
        CatalogType.COUNTER_KEY to ::counterKeys,
        CatalogType.SOUND to { document.soundCatalog.sounds.map { it.id } },
        CatalogType.SOUND_LOOP to { document.soundCatalog.loops.map { it.id } },
        CatalogType.EFFECT to { document.effectCatalog.effects.map { it.id } },
    )

    private fun levelIds(): List<String> = document.levelCatalog.levels.map { it.id }

    private fun actions(form: FormValues): List<String> {
        if (form.selection == AssetSelection.Sounds) return SpriteAction.entries.map { it.id }
        val selection = form.selection as? AssetSelection.MapElement ?: return emptyList()
        val actions = MapActions(document.factoryMap, document.interactionCatalog)
        return when (selection.kind) {
            MapElementKind.BUILDING -> SkinActionCatalog.building
            MapElementKind.PROP -> SkinActionCatalog.prop
            MapElementKind.ROUTE -> actions.ofActors(form.root.texts("actorIds") + form.local.texts("actorIds"))
            MapElementKind.MEETING -> actions.ofMeetingRole(selection.id, form.local.text("id"))
            MapElementKind.BELT, MapElementKind.ACTOR -> emptyList()
        }
    }

    private fun meetingRoles(meetingId: String): List<String> =
        MeetingCollection.find(document, meetingId)?.roles?.map { it.id }.orEmpty()

    /** The all-levels total of every event counter, and the keys the encounters write, as written. */
    private fun counterKeys(): List<String> =
        (EventCounters.all.map { "${it.counterName}.${GameEvent.ALL_SCOPE}" } + writtenKeys()).distinct()

    private fun writtenKeys(): List<String> = document.encounterCatalog.encounters
        .mapNotNull { (it.effect as? EncounterEffect.IncrementCounter)?.counterKey }
        .filter(String::isNotEmpty)

    private fun writtenCounters(): List<CounterKeyParts> {
        val levelIds = levelIds()
        return writtenKeys().mapNotNull { readableCounterKey(it, levelIds) }
    }

    private fun suffixes(form: FormValues): List<String> {
        val counterName = form.local.text("counterName")
        val written = writtenCounters().filter { it.counterName == counterName }.mapNotNull { it.suffix }
        val events = EventCounters.find(counterName)?.breakdowns.orEmpty().flatMap { breakdown ->
            breakdown.fold(listOf("")) { heads, dimension ->
                heads.flatMap { head ->
                    values(dimension, form).map { listOf(head, dimension.name, it).filter(String::isNotEmpty) }
                        .map { it.joinToString(".") }
                }
            }
        }
        return (events + written).distinct()
    }

    private fun values(dimension: CounterDimension, form: FormValues): List<String> = when (dimension) {
        is CounterDimension.Values -> dimension.values
        is CounterDimension.Text -> emptyList()
        is CounterDimension.Ids -> when (dimension.catalog) {
            CounterCatalog.PRODUCT -> ids(CatalogType.PRODUCT, form)
            CounterCatalog.PLACED_OBJECT -> ids(CatalogType.UPGRADE_TARGET, form)
            CounterCatalog.INTERACTION -> InteractionCollection.ids(document)
            CounterCatalog.MAP_ACTOR -> ids(CatalogType.ACTOR, form)
            CounterCatalog.MAP_MEETING -> ids(CatalogType.MEETING, form)
            CounterCatalog.MAP_ELEMENT -> listOf(BuildingCollection, ActorCollection, RouteCollection, PropCollection)
                .flatMap { it.ids(document) }
                .distinct()
            CounterCatalog.VISITOR -> ids(CatalogType.VISITOR, form)
        }
    }

    private fun JsonObject.text(field: String): String = (this[field] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun JsonObject.texts(field: String): List<String> =
        (this[field] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

    private companion object {
        const val NONE_LABEL = "(none)"
    }
}
