package com.faultory.editor.model

import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.EncounterCatalog
import com.faultory.core.encounters.EncounterDefinition
import com.faultory.core.encounters.EncounterEffect
import com.faultory.core.encounters.EncounterEngine
import com.faultory.core.encounters.EventBus
import com.faultory.core.encounters.ShiftStartedEvent
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.EncounterProgressRepository
import com.faultory.core.save.GameSave
import com.faultory.core.save.SaveRepository
import com.faultory.editor.ui.inspector.Defaults
import kotlin.test.Test
import kotlin.test.assertEquals

/** The editor offers no effect that does nothing in the game. */
class EncounterEffectsTest {
    /** It counts its own runs: one per shift start, and one more when an effect fires it. */
    private val target = EncounterDefinition(
        id = "target",
        condition = Condition.Always,
        effect = EncounterEffect.IncrementCounter("target.runs"),
        oneShot = false,
    )

    /** Per offered effect: a use of it, and the counters and triggered ids that show that it ran. */
    private val expected = mapOf(
        "incrementCounter" to Triple(
            EncounterEffect.IncrementCounter("met", 2),
            mapOf("met" to 2L, "target.runs" to 1L),
            emptySet(),
        ),
        "markTriggered" to Triple(EncounterEffect.MarkTriggered, mapOf("target.runs" to 1L), setOf("source")),
        "fireEvent" to Triple(EncounterEffect.FireEvent("target"), mapOf("target.runs" to 2L), emptySet()),
    )

    @Test
    fun `every offered effect changes encounter progress`() {
        val offered = Defaults.subtypes(EncounterEffect.serializer().descriptor).keys

        assertEquals(expected.keys, offered)
        expected.forEach { (type, case) ->
            val (effect, counters, triggered) = case
            val progress = run(effect)
            assertEquals(counters, progress.counters.filterKeys { !it.startsWith("shift.") }, type)
            assertEquals(triggered, progress.triggeredEncounterIds, type)
        }
    }

    private fun run(effect: EncounterEffect): EncounterProgress {
        val bus = EventBus()
        val progressRepository = object : EncounterProgressRepository {
            override fun load() = EncounterProgress()
            override fun save(progress: EncounterProgress) = Unit
        }
        val saves = object : SaveRepository {
            override fun hasSlot(slotId: String) = false
            override fun load(slotId: String): GameSave? = null
            override fun save(save: GameSave) = Unit
        }
        val engine = EncounterEngine(
            encounterCatalog = EncounterCatalog(
                listOf(EncounterDefinition("source", Condition.Always, effect, oneShot = false), target),
            ),
            conditionLibrary = ConditionLibrary(),
            progressRepository = progressRepository,
            saveRepository = saves,
            eventBus = bus,
            levelIds = emptyList(),
        )
        bus.publish(ShiftStartedEvent("level"))
        return engine.progress
    }
}
