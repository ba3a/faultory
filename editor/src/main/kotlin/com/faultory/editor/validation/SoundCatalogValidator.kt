package com.faultory.editor.validation

import com.faultory.core.audio.SoundCatalog
import com.faultory.core.encounters.EventCounters
import com.faultory.core.graphics.SpriteAction
import com.faultory.editor.ui.inspector.ReferenceChoices
import com.faultory.editor.ui.tree.AssetSelection
import java.nio.file.InvalidPathException
import java.nio.file.Path
import kotlin.io.path.isRegularFile

/** Everything that makes a sound names one that exists, and every sound has its files. */
object SoundCatalogValidator : Validator<AssetSelection.Sounds> {
    override fun validate(selection: AssetSelection.Sounds, context: ValidationContext): List<ValidationIssue> {
        val catalog = context.document.soundCatalog
        return idIssues("sounds", catalog.sounds.map { it.id }) + idIssues("loops", catalog.loops.map { it.id }) +
            soundReferences(catalog) + loopReferences(catalog) + occasionIssues(catalog) +
            breakdownIssues(catalog, ReferenceChoices(context.document)) +
            spreadIssues(catalog) + cueIssues(catalog) + fileIssues(catalog, context.assetsRoot)
    }

    private fun idIssues(field: String, ids: List<String>): List<ValidationIssue> =
        ids.groupBy { it }.mapNotNull { (id, same) ->
            when {
                id.isBlank() -> error(field, "an id must not be blank")
                same.size > 1 -> error(field, "Duplicate id '$id'")
                else -> null
            }
        }

    private fun soundReferences(catalog: SoundCatalog): List<ValidationIssue> {
        val named = catalog.eventSounds.map { "eventSounds" to it.sound } +
            catalog.interfaceSounds.map { "interfaceSounds" to it.sound } +
            catalog.actionCues.map { "actionCues" to it.sound }
        return unknown("sound", named, catalog.sounds.map { it.id })
    }

    private fun loopReferences(catalog: SoundCatalog): List<ValidationIssue> {
        val named = catalog.actionLoops.map { "actionLoops" to it.loop } +
            listOfNotNull(catalog.beltLoop?.let { "beltLoop" to it }, catalog.roomLoop?.let { "roomLoop" to it })
        return unknown("loop", named, catalog.loops.map { it.id })
    }

    private fun occasionIssues(catalog: SoundCatalog): List<ValidationIssue> {
        val events = catalog.eventSounds.map { "eventSounds" to it.counterName }
        val actions = catalog.actionCues.map { "actionCues" to it.action } +
            catalog.actionLoops.map { "actionLoops" to it.action }
        val eventKeys = catalog.eventSounds.map { listOfNotNull(it.counterName, it.suffix).joinToString(".") }
        return unknown("event", events, EventCounters.all.map { it.counterName }) +
            unknown("action", actions, SpriteAction.entries.map { it.id }) +
            // The game plays one sound for an occasion, so a second entry would stay silent.
            repeated("eventSounds", eventKeys) +
            repeated("interfaceSounds", catalog.interfaceSounds.map { it.moment.name }) +
            repeated("actionCues", catalog.actionCues.map { it.action }) +
            repeated("actionLoops", catalog.actionLoops.map { it.action })
    }

    private fun breakdownIssues(catalog: SoundCatalog, choices: ReferenceChoices): List<ValidationIssue> =
        catalog.eventSounds
            .filter { EventCounters.find(it.counterName) != null }
            .filterNot { choices.isKnownBreakdown(AssetSelection.Sounds, it.counterName, it.suffix) }
            .map { error("eventSounds", "'${it.counterName}' has no breakdown '${it.suffix}'") }

    /** A larger spread would turn the volume negative. */
    private fun spreadIssues(catalog: SoundCatalog): List<ValidationIssue> =
        catalog.sounds.filterNot { it.volumeSpread in 0f..1f }
            .map { error("sounds", "'${it.id}': volumeSpread must be from 0 to 1") }

    private fun cueIssues(catalog: SoundCatalog): List<ValidationIssue> = catalog.actionCues.flatMap { cue ->
        listOfNotNull(
            error("actionCues", "'${cue.action}': cycleSeconds must be above 0").takeUnless { cue.cycleSeconds > 0f },
            error("actionCues", "'${cue.action}': a phase must be from 0 to below 1")
                .takeUnless { cue.moments.all { it.phase in 0f..<1f } }
        )
    }

    private fun fileIssues(catalog: SoundCatalog, assetsRoot: Path): List<ValidationIssue> {
        val files = catalog.sounds.flatMap { sound -> sound.files.map { "sounds" to it } } +
            catalog.loops.map { "loops" to it.file } + listOfNotNull(catalog.music?.let { "music" to it.file })
        return files.filterNot { (_, file) -> isFile(assetsRoot, file) }
            .map { (field, file) -> error(field, "The sound file '$file' is missing") } +
            catalog.sounds.filter { it.files.isEmpty() }.map { error("sounds", "'${it.id}' has no files") }
    }

    private fun isFile(assetsRoot: Path, file: String): Boolean = try {
        assetsRoot.resolve(file).isRegularFile()
    } catch (_: InvalidPathException) {
        false
    }

    private fun unknown(kind: String, named: List<Pair<String, String>>, known: List<String>): List<ValidationIssue> =
        named.filterNot { it.second in known }.map { (field, id) -> error(field, "Unknown $kind '$id'") }

    private fun repeated(field: String, keys: List<String>): List<ValidationIssue> =
        keys.groupBy { it }.filterValues { it.size > 1 }.keys.map { error(field, "'$it' has more than one entry") }

    private fun error(field: String, message: String) = ValidationIssue(Severity.ERROR, message, fieldName = field)
}
