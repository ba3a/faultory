package com.faultory.core.capture

import com.faultory.core.config.CaptureSettings
import com.faultory.core.save.MapProgressRepository
import com.faultory.core.save.PlayerPreferences
import com.faultory.core.save.SavePathResolver
import com.faultory.core.save.beginVisit

/**
 * Where a tainted capture run's saves, encounter progress, preferences and exported frames live -
 * [CaptureSettings.saveRootOverride] if given, else [SavePathResolver.captureRootDirectory]. Never
 * [SavePathResolver.defaultRootDirectory] for a tainted run - that is the one invariant capture
 * mode exists to keep. See the "Capture mode" section of CLAUDE.md.
 */
fun resolvedSaveRoot(settings: CaptureSettings): String =
    settings.saveRootOverride ?: SavePathResolver.captureRootDirectory()

/**
 * The root every persistence repository (`saveRepository`, `encounterProgressRepository`,
 * `preferencesRepository`) is built against. Pure and Gdx-free on purpose - [CaptureIsolationTest]
 * is what guarantees a tainted run can never resolve to the player's real save root, and it
 * exercises this function directly rather than [com.faultory.core.FaultoryGame], which needs a
 * live LibGDX context to construct at all.
 */
fun persistenceRootFor(settings: CaptureSettings): String =
    if (settings.isTainted) resolvedSaveRoot(settings) else SavePathResolver.defaultRootDirectory()

/** The preferences of a player who has stored none: an active capture run starts without hints. */
fun defaultPreferencesFor(settings: CaptureSettings): PlayerPreferences =
    PlayerPreferences(hintsEnabled = !settings.isActive)

private const val CAPTURE_VISIT_NUMBER = 1L

/** The visit the map shows: the next one of [progress], or in capture always the same one. */
fun mapVisitNumberFor(settings: CaptureSettings, progress: MapProgressRepository): Long =
    if (settings.isActive) CAPTURE_VISIT_NUMBER else progress.beginVisit()
