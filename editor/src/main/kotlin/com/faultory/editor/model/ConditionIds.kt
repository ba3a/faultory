package com.faultory.editor.model

import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.CounterCatalog
import com.faultory.core.encounters.CounterDimension
import com.faultory.core.encounters.EncounterEffect
import com.faultory.core.encounters.EventCounters
import com.faultory.core.encounters.readableCounterKey
import com.faultory.core.shop.PlacedShopObjectKind

/** What an id inside a condition names; [idsIn] lists the entries there are of it. */
enum class ConditionIdKind(val label: String, val idsIn: (EditorDocument) -> List<String>) {
    LEVEL("level", { document -> document.levelCatalog.levels.map { it.id } }),
    ENCOUNTER("encounter", { EncounterCollection.ids(it) }),
    CONDITION("named condition", { NamedConditionCollection.ids(it) }),
    PRODUCT("product", { document -> document.shopCatalog.products.map { it.id } }),
    WORKER("worker", { document -> document.shopCatalog.workers.map { it.id } }),
    MACHINE("machine", { document -> document.shopCatalog.machines.map { it.id } }),
    INTERACTION("interaction", { InteractionCollection.ids(it) }),
    VISITOR("visitor", { VisitorCollection.ids(it) }),
    ACTOR("actor", { ActorCollection.ids(it) }),
    MEETING("meeting", { MeetingCollection.ids(it) }),
    BUILDING("building", { BuildingCollection.ids(it) }),
    ROUTE("route", { RouteCollection.ids(it) }),
    PROP("prop", { PropCollection.ids(it) }),

    /** A counter value that is the id of a worker or of a machine. */
    PLACED_OBJECT("worker or machine", { WORKER.idsIn(it) + MACHINE.idsIn(it) }),

    /** A counter value that is the id of a building, actor, route or prop. */
    MAP_ELEMENT("map element", { document ->
        listOf(BUILDING, ACTOR, ROUTE, PROP).flatMap { it.idsIn(document) }.distinct()
    });

    /** The kinds under which a condition can name an entry of this kind. */
    fun readAs(): Set<ConditionIdKind> = when (this) {
        WORKER, MACHINE -> setOf(this, PLACED_OBJECT)
        ACTOR, BUILDING, ROUTE, PROP -> setOf(this, MAP_ELEMENT)
        else -> setOf(this)
    }
}

data class ConditionId(val kind: ConditionIdKind, val id: String)

/**
 * The ids an authored condition names, at any depth. Every tool that renames, references or
 * validates ids in conditions reads them through this and [renameId].
 */
fun Condition.ids(): Set<ConditionId> =
    ownId()?.let { setOf(it) } ?: operands().flatMapTo(linkedSetOf()) { it.ids() }

fun Condition.names(kind: ConditionIdKind, id: String): Boolean {
    val ids = ids()
    return kind.readAs().any { ConditionId(it, id) in ids }
}

/** Null for a belt: no condition names one. */
fun MapElementKind.conditionKind(): ConditionIdKind? = when (this) {
    MapElementKind.BUILDING -> ConditionIdKind.BUILDING
    MapElementKind.BELT -> null
    MapElementKind.ACTOR -> ConditionIdKind.ACTOR
    MapElementKind.ROUTE -> ConditionIdKind.ROUTE
    MapElementKind.MEETING -> ConditionIdKind.MEETING
    MapElementKind.PROP -> ConditionIdKind.PROP
}

/** The id a leaf names. Exhaustive, so that a new condition type has to say whether it names one. */
private fun Condition.ownId(): ConditionId? = when (this) {
    is Condition.LevelCompleted -> ConditionId(ConditionIdKind.LEVEL, levelId)
    is Condition.LevelNotCompleted -> ConditionId(ConditionIdKind.LEVEL, levelId)
    is Condition.FactoryMetricAtLeast -> levelId?.let { ConditionId(ConditionIdKind.LEVEL, it) }
    is Condition.EncounterTriggered -> ConditionId(ConditionIdKind.ENCOUNTER, encounterId)
    is Condition.Ref -> ConditionId(ConditionIdKind.CONDITION, refId)
    is Condition.ProductsShipped -> productId?.let { ConditionId(ConditionIdKind.PRODUCT, it) }
    is Condition.ObjectPlaced -> ConditionId(kind.idKind(), catalogId)
    is Condition.CounterAtLeast -> suffix?.let { countedId(counterName, it) }?.conditionId()
    Condition.Always, Condition.Never,
    is Condition.CalendarBetween, is Condition.Random,
    is Condition.And, is Condition.Or, is Condition.Xor, is Condition.Not -> null
}

private fun PlacedShopObjectKind.idKind(): ConditionIdKind = when (this) {
    PlacedShopObjectKind.WORKER -> ConditionIdKind.WORKER
    PlacedShopObjectKind.MACHINE -> ConditionIdKind.MACHINE
}

/** The id inside a counter suffix such as `quality.good.product.<id>`, and where it stands. */
private data class CountedId(val catalog: CounterCatalog, val id: String, val range: IntRange) {
    fun conditionId() = ConditionId(catalog.idKind(), id)
}

private fun countedId(counterName: String, suffix: String): CountedId? =
    EventCounters.find(counterName)?.breakdowns.orEmpty().firstNotNullOfOrNull { breakdown ->
        val ids = breakdown.filterIsInstance<CounterDimension.Ids>().singleOrNull()
            ?: return@firstNotNullOfOrNull null
        val pattern = breakdown.joinToString("\\.") { "${Regex.escape(it.name)}\\.${it.valuePattern()}" }
        val id = Regex(pattern).matchEntire(suffix)?.groups?.get(1)
        id?.let { CountedId(ids.catalog, it.value, it.range) }
    }

/** Only an id is captured. */
private fun CounterDimension.valuePattern(): String = when (this) {
    is CounterDimension.Ids -> "(.+)"
    is CounterDimension.Values -> values.joinToString("|", "(?:", ")") { Regex.escape(it) }
    is CounterDimension.Text -> "(?:.+?)"
}

private fun CounterCatalog.idKind(): ConditionIdKind = when (this) {
    CounterCatalog.PRODUCT -> ConditionIdKind.PRODUCT
    CounterCatalog.PLACED_OBJECT -> ConditionIdKind.PLACED_OBJECT
    CounterCatalog.INTERACTION -> ConditionIdKind.INTERACTION
    CounterCatalog.MAP_ACTOR -> ConditionIdKind.ACTOR
    CounterCatalog.MAP_MEETING -> ConditionIdKind.MEETING
    CounterCatalog.MAP_ELEMENT -> ConditionIdKind.MAP_ELEMENT
    CounterCatalog.VISITOR -> ConditionIdKind.VISITOR
}

/** [suffix] of [counterName] with [newId] where it names [id]. */
private fun renameSuffix(counterName: String, suffix: String, id: ConditionId, newId: String): String {
    val counted = countedId(counterName, suffix)?.takeIf { it.conditionId() == id } ?: return suffix
    return suffix.replaceRange(counted.range, newId)
}

/** A counter key an encounter writes, as its scope and the id its suffix names. */
private data class WrittenKey(val counterName: String, val scope: String, val suffix: String?) {
    fun names(kind: ConditionIdKind, id: String): Boolean {
        if (kind == ConditionIdKind.LEVEL) return scope == id
        val counted = suffix?.let { countedId(counterName, it) }?.conditionId() ?: return false
        return counted.id == id && counted.kind in kind.readAs()
    }

    fun rename(id: ConditionId, newId: String): WrittenKey = copy(
        scope = if (id.kind == ConditionIdKind.LEVEL && scope == id.id) newId else scope,
        suffix = suffix?.let { renameSuffix(counterName, it, id, newId) },
    )

    override fun toString() = listOfNotNull(counterName, scope, suffix).joinToString(".")
}

private fun writtenKey(key: String, levelIds: Collection<String>): WrittenKey? {
    val (counterName, suffix) = readableCounterKey(key, levelIds) ?: return null
    val rest = key.removePrefix("$counterName.")
    return WrittenKey(counterName, suffix?.let { rest.removeSuffix(".$it") } ?: rest, suffix)
}

/** The encounters that write a counter key naming [id]. */
fun EditorDocument.encountersWriting(kind: ConditionIdKind, id: String): List<String> {
    val levelIds = ConditionIdKind.LEVEL.idsIn(this) + id
    return encounterCatalog.encounters
        .filter {
            val effect = it.effect as? EncounterEffect.IncrementCounter
            effect != null && writtenKey(effect.counterKey, levelIds)?.names(kind, id) == true
        }
        .map { it.id }
}

/**
 * Follows a rename through every condition, written counter key, event effect and event sound. The entry is already renamed
 * here, so an id that another entry of a wider catalog still has stays as authored.
 */
fun EditorDocument.renameInPlot(kind: ConditionIdKind, oldId: String, newId: String): EditorDocument =
    kind.readAs().filter { oldId !in it.idsIn(this) }.fold(this) { document, read ->
        val id = ConditionId(read, oldId)
        val levelIds = ConditionIdKind.LEVEL.idsIn(document) + oldId
        document.rewriteConditions { it.renameId(read, oldId, newId) }
            .rewriteCounterKeys { writtenKey(it, levelIds)?.rename(id, newId)?.toString() ?: it }
            .rewriteEventSuffixes { counterName, suffix -> renameSuffix(counterName, suffix, id, newId) }
    }

private fun EditorDocument.rewriteEventSuffixes(rewrite: (String, String) -> String): EditorDocument = copy(
    effectCatalog = effectCatalog.copy(
        eventEffects = effectCatalog.eventEffects.map { entry ->
            entry.copy(suffix = entry.suffix?.let { rewrite(entry.counterName, it) })
        }
    ),
    soundCatalog = soundCatalog.copy(
        eventSounds = soundCatalog.eventSounds.map { entry ->
            entry.copy(suffix = entry.suffix?.let { rewrite(entry.counterName, it) })
        }
    )
)

private fun EditorDocument.rewriteCounterKeys(rewrite: (String) -> String): EditorDocument = copy(
    encounterCatalog = encounterCatalog.copy(
        encounters = encounterCatalog.encounters.map {
            val effect = it.effect as? EncounterEffect.IncrementCounter ?: return@map it
            it.copy(effect = effect.copy(counterKey = rewrite(effect.counterKey)))
        }
    )
)

fun Condition.renameId(kind: ConditionIdKind, oldId: String, newId: String): Condition = rewriteLeaves { leaf ->
    if (leaf.ownId() != ConditionId(kind, oldId)) return@rewriteLeaves leaf
    when (leaf) {
        is Condition.LevelCompleted -> leaf.copy(levelId = newId)
        is Condition.LevelNotCompleted -> leaf.copy(levelId = newId)
        is Condition.FactoryMetricAtLeast -> leaf.copy(levelId = newId)
        is Condition.EncounterTriggered -> leaf.copy(encounterId = newId)
        is Condition.Ref -> leaf.copy(refId = newId)
        is Condition.ProductsShipped -> leaf.copy(productId = newId)
        is Condition.ObjectPlaced -> leaf.copy(catalogId = newId)
        is Condition.CounterAtLeast ->
            leaf.copy(suffix = leaf.suffix?.let { renameSuffix(leaf.counterName, it, ConditionId(kind, oldId), newId) })
        else -> error("$leaf names an id it cannot rename")
    }
}

/** The condition with [rewrite] applied to everything that is not an operator. */
fun Condition.rewriteLeaves(rewrite: (Condition) -> Condition): Condition = when (this) {
    is Condition.And -> copy(operands = operands.map { it.rewriteLeaves(rewrite) })
    is Condition.Or -> copy(operands = operands.map { it.rewriteLeaves(rewrite) })
    is Condition.Xor -> copy(operands = operands.map { it.rewriteLeaves(rewrite) })
    is Condition.Not -> copy(operand = operand.rewriteLeaves(rewrite))
    else -> rewrite(this)
}

fun Condition.operands(): List<Condition> = when (this) {
    is Condition.And -> operands
    is Condition.Or -> operands
    is Condition.Xor -> operands
    is Condition.Not -> listOf(operand)
    else -> emptyList()
}
