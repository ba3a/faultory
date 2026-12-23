package com.faultory.core.encounters

import com.faultory.core.shop.TileCoordinate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EventCountersTest {
    @Test
    fun `the list holds every event type with the breakdowns it writes`() {
        val events = concreteTypes(GameEvent::class.java).distinct().map { type -> instancesOf(type) }

        assertEquals(
            events.map { it.first().counterName }.sorted(),
            EventCounters.all.map { it.counterName }.sorted(),
        )
        for (instances in events) {
            val counter = checkNotNull(EventCounters.find(instances.first().counterName))
            val written = instances.flatMap { writtenBreakdowns(it) }
            assertEquals(
                counter.breakdowns.map { pairs -> pairs.map { it.name } }.toSet(),
                written.map { pairs -> pairs.map { it.first } }.toSet(),
                counter.counterName,
            )
            for (dimension in counter.breakdowns.flatten().filterIsInstance<CounterDimension.Values>()) {
                val values = written.flatten().filter { it.first == dimension.name }.map { it.second }.toSet()
                assertEquals(dimension.values.toSet(), values, "${counter.counterName}.${dimension.name}")
            }
        }
        assertTrue(events.size > 1)
    }

    @Test
    fun `a key is readable when it has a scope after the name`() {
        val levels = listOf("level-1")

        assertEquals(CounterKeyParts("my.counter", null), readableCounterKey("my.counter.__all__", levels))
        assertEquals(CounterKeyParts("met", "boss.x"), readableCounterKey("met.level-1.boss.x", levels))
        assertNull(readableCounterKey("my.counter", levels))
        assertNull(readableCounterKey("__all__", levels))
        assertNull(readableCounterKey("met.level-2", levels))
    }

    /** The `dimension to value` pairs of each breakdown key the event writes. */
    private fun writtenBreakdowns(event: GameEvent): List<List<Pair<String, String>>> =
        event.counterKeys(SCOPE)
            .map { it.removePrefix("${event.counterName}.").substringAfter('.', "") }
            .filter { it.isNotEmpty() }
            .map { suffix -> suffix.split('.').chunked(2).map { it[0] to it[1] } }

    private fun concreteTypes(type: Class<*>): List<Class<*>> =
        type.permittedSubclasses?.flatMap { concreteTypes(it) } ?: listOf(type)

    /** One instance for every combination of the values its parameters can take. */
    private fun instancesOf(type: Class<*>): List<GameEvent> {
        type.fields.firstOrNull { it.name == "INSTANCE" }?.let { return listOf(it.get(null) as GameEvent) }
        val constructor = type.constructors.single { constructor -> constructor.parameters.none { it.isSynthetic } }
        val combinations = constructor.parameterTypes.fold(listOf(emptyList<Any?>())) { built, parameter ->
            built.flatMap { arguments -> samples(parameter).map { arguments + it } }
        }
        return combinations.mapNotNull { arguments ->
            // A null sample does not suit a parameter that is not nullable.
            runCatching { constructor.newInstance(*arguments.toTypedArray()) as GameEvent }.getOrNull()
        }
    }

    private fun samples(type: Class<*>): List<Any?> = when {
        type.isEnum -> type.enumConstants.toList() + null
        type == String::class.java -> listOf("sample", null)
        type == Int::class.javaPrimitiveType -> listOf(2)
        type == Boolean::class.javaPrimitiveType -> listOf(true, false)
        type == TileCoordinate::class.java -> listOf(TileCoordinate(0, 0))
        else -> error("No sample for ${type.name}")
    }

    private companion object {
        const val SCOPE = "level-1"
    }
}
