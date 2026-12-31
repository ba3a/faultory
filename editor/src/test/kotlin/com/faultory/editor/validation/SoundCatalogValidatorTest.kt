package com.faultory.editor.validation

import com.faultory.core.audio.ActionCue
import com.faultory.core.audio.ActionLoop
import com.faultory.core.audio.CueMoment
import com.faultory.core.audio.EventSound
import com.faultory.core.audio.SoundCatalog
import com.faultory.core.graphics.SpriteAction
import com.faultory.editor.EditorFixtures
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.inspector.CatalogType
import com.faultory.editor.ui.inspector.FormValues
import com.faultory.editor.ui.inspector.ReferenceChoices
import com.faultory.editor.ui.tree.AssetSelection
import kotlin.test.Test
import kotlin.test.assertEquals

class SoundCatalogValidatorTest {
    private val assets = EditorFixtures.shippedAssets()
    private val document = AssetRepository(assets).load()

    private fun issues(change: (SoundCatalog) -> SoundCatalog): List<ValidationIssue> {
        val changed = document.copy(soundCatalog = change(document.soundCatalog))
        return ValidatorRegistry.validate(
            AssetSelection.Sounds,
            ValidationContext(changed, assets, AssetSelection.Sounds)
        )
    }

    @Test
    fun `the shipped sounds have no findings`() {
        assertEquals(emptyList(), issues { it })
    }

    @Test
    fun `an unknown name, a repeated occasion and a phase past the cycle are errors`() {
        val found = issues {
            it.copy(
                eventSounds = it.eventSounds + it.eventSounds.first() + EventSound("no.event", "none"),
                actionCues = listOf(ActionCue("walk", "footstep", listOf(CueMoment(1f)), cycleSeconds = 0f)),
                actionLoops = listOf(ActionLoop("working", "none")),
                roomLoop = "nowhere"
            )
        }

        assertEquals(
            setOf(
                "Unknown sound 'none'",
                "Unknown loop 'none'",
                "Unknown loop 'nowhere'",
                "Unknown event 'no.event'",
                "'${document.soundCatalog.eventSounds.first().counterName}' has more than one entry",
                "'walk': cycleSeconds must be above 0",
                "'walk': a phase must be from 0 to below 1"
            ),
            found.map { it.message }.toSet()
        )
    }

    @Test
    fun `one event can have a sound for each breakdown, but only for one that exists`() {
        val found = issues {
            val entry = EventSound("visitor.entered", it.sounds.first().id)
            it.copy(eventSounds = listOf(entry, entry.copy(suffix = "kind.cat"), entry.copy(suffix = "kind.dog")))
        }

        assertEquals(listOf("'visitor.entered' has no breakdown 'kind.dog'"), found.map { it.message })
    }

    @Test
    fun `a volume spread past the whole volume is an error`() {
        val found = issues {
            it.copy(sounds = listOf(it.sounds.first().copy(volumeSpread = 1.5f)) + it.sounds.drop(1))
        }

        assertEquals(
            listOf("'${document.soundCatalog.sounds.first().id}': volumeSpread must be from 0 to 1"),
            found.map { it.message }
        )
    }

    @Test
    fun `a missing file and a repeated id are errors`() {
        val found = issues {
            val first = it.sounds.first()
            it.copy(sounds = it.sounds + first.copy(files = listOf("audio/none.ogg", "audio/?")))
        }

        assertEquals(
            setOf(
                "Duplicate id '${document.soundCatalog.sounds.first().id}'",
                "The sound file 'audio/none.ogg' is missing",
                "The sound file 'audio/?' is missing"
            ),
            found.map { it.message }.toSet()
        )
    }

    @Test
    fun `the pickers of the form offer sounds, loops and every action`() {
        val choices = ReferenceChoices(document)
        val form = FormValues(AssetSelection.Sounds)

        assertEquals(document.soundCatalog.sounds.map { it.id }, choices.ids(CatalogType.SOUND, form))
        assertEquals(document.soundCatalog.loops.map { it.id }, choices.ids(CatalogType.SOUND_LOOP, form))
        assertEquals(SpriteAction.entries.map { it.id }, choices.ids(CatalogType.ACTION, form))
    }
}
