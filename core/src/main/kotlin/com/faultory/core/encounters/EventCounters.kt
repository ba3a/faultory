package com.faultory.core.encounters

import com.faultory.core.content.WorkerRole
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.shop.ViolationKind
import com.faultory.core.shop.WorkerAssignmentFailureReason

/** A catalog that the values of a breakdown are ids of. */
enum class CounterCatalog { PRODUCT, PLACED_OBJECT, INTERACTION, MAP_ACTOR, MAP_MEETING, MAP_ELEMENT, VISITOR }

/** One `<name>.<value>` pair of a breakdown key, and what its value can be. */
sealed interface CounterDimension {
    val name: String

    data class Values(override val name: String, val values: List<String>) : CounterDimension

    data class Ids(override val name: String, val catalog: CounterCatalog) : CounterDimension

    /** A value with no closed list. */
    data class Text(override val name: String) : CounterDimension
}

/** A counter some event accumulates; each entry of [breakdowns] is one suffix a condition can read. */
data class EventCounter(val counterName: String, val breakdowns: List<List<CounterDimension>> = emptyList())

/**
 * Every counter the events accumulate, for authoring a [Condition.CounterAtLeast].
 * `EventCountersTest` compares this list with every [GameEvent] type.
 */
object EventCounters {
    private val product = CounterDimension.Ids("product", CounterCatalog.PRODUCT)
    private val catalog = CounterDimension.Ids("catalog", CounterCatalog.PLACED_OBJECT)
    private val actor = CounterDimension.Ids("actor", CounterCatalog.MAP_ACTOR)
    private val meeting = CounterDimension.Ids("meeting", CounterCatalog.MAP_MEETING)
    private val element = CounterDimension.Ids("element", CounterCatalog.MAP_ELEMENT)
    private val visitorKind = CounterDimension.Ids("kind", CounterCatalog.VISITOR)
    private val quality = CounterDimension.Values(
        "quality",
        (ProductQuality.entries - ProductQuality.ANY).map { it.name.lowercase() },
    )
    private val role = CounterDimension.Values("role", names<WorkerRole>() + "unassigned")

    val all: List<EventCounter> = listOf(
        counter("shift.started"),
        counter("prep.ended", values("cause", names<PrepEndCause>())),
        counter("level.completed", values("result", listOf("passed", "failed")), CounterDimension.Text("stars")),
        counter("workforce.replaced"),
        counter("cash.earned", values("reason", names<CashFlowReason>())),
        counter("cash.spent", values("reason", names<CashFlowReason>())),
        counter("object.placed", catalog),
        counter("object.rotated"),
        counter("object.upgraded", catalog),
        counter("object.sold", values("kind", names<PlacedShopObjectKind>()), catalog),
        counter("worker.autoAssignSkipped", values("reason", names<AutoAssignSkipReason>())),
        counter("worker.assigned", values("assignment", names<WorkerAssignmentKind>())),
        counter("worker.assignmentRejected", values("reason", names<WorkerAssignmentFailureReason>())),
        counter("production.started"),
        counter("production.cancelled"),
        counter("production.completed", values("fault", names<ProductFaultReason>() + "good"), product),
        counter("sabotage.committed"),
        counter("machine.inputLoaded", values("source", names<MachineInputSource>())),
        counter("machine.faultyStored"),
        counter("machine.broken", catalog),
        counter("machine.repairStarted"),
        counter("machine.repaired"),
        counter("machine.updateStarted"),
        counter("machine.updateEnded"),
        counter("product.supplied"),
        counter("product.placedOnBelt"),
        counter("product.placedOnFloor"),
        counter("product.pickedUp", role),
        counter("product.handedOver", role),
        counter("product.destroyed"),
        EventCounter("shipped", listOf(listOf(product), listOf(quality), listOf(quality, product))),
        counter("qa.started"),
        counter("qa.completed", values("outcome", names<QaOutcome>())),
        counter("security.saboteurSpotted"),
        counter("security.sabotageStopped"),
        counter("security.pursuitAbandoned"),
        counter("security.visitorSpotted", visitorKind),
        counter("cleaner.spawned"),
        counter("wave.announced"),
        counter("wave.started"),
        counter("visitor.entered", visitorKind),
        counter("visitor.reachedTarget", visitorKind),
        counter("visitor.left", visitorKind),
        counter("visitor.escorted", visitorKind),
        counter("visitor.violationWrittenUp", values("violation", names<ViolationKind>())),
        counter("worker.tipsy"),
        counter("worker.sober"),
        counter("worker.taken"),
        counter("worker.returned"),
        counter("worker.costumePutOn"),
        counter("worker.costumeTakenOff"),
        counter("units.fallen"),
        counter("units.stoodUp"),
        counter("worker.beltBoarded"),
        counter("worker.beltLeft"),
        counter("worker.machineEntered"),
        counter("worker.machineLeft"),
        counter("worker.pathBlocked"),
        counter("tile.wetted"),
        counter("tile.dried"),
        counter("interaction.started", CounterDimension.Ids("definition", CounterCatalog.INTERACTION)),
        counter("interaction.completed"),
        counter("interaction.abandoned"),
        counter("map.opened"),
        counter("map.actorEntered", actor),
        counter("map.actorLeft", actor),
        counter("map.meetingStarted", meeting),
        counter("map.meetingEnded", meeting),
        counter("map.elementClicked", element),
        counter("map.stageChanged", element),
    )

    fun find(counterName: String): EventCounter? = all.firstOrNull { it.counterName == counterName }

    /** A counter whose [dimensions] are each a breakdown of its own. */
    private fun counter(counterName: String, vararg dimensions: CounterDimension) =
        EventCounter(counterName, dimensions.map { listOf(it) })

    private fun values(name: String, values: List<String>) = CounterDimension.Values(name, values)

    private inline fun <reified E : Enum<E>> names(): List<String> = enumValues<E>().map { it.name.lowercase() }
}

/** The parts of a key that a [Condition.CounterAtLeast] can read. */
data class CounterKeyParts(val counterName: String, val suffix: String?)

/** [key] as `<counterName>.<scope>[.<suffix>]`, or null when no condition can read it. */
fun readableCounterKey(key: String, levelIds: Collection<String>): CounterKeyParts? {
    val scopes = (levelIds + GameEvent.ALL_SCOPE + GameEvent.UNKNOWN_SCOPE).joinToString("|") { Regex.escape(it) }
    val match = Regex("(.+?)\\.(?:$scopes)(?:\\.(.+))?").matchEntire(key) ?: return null
    val (counterName, suffix) = match.destructured
    return CounterKeyParts(counterName, suffix.ifEmpty { null })
}
