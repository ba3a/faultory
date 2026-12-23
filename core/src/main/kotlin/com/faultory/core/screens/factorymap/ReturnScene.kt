package com.faultory.core.screens.factorymap

import com.faultory.core.save.MapProgressRepository
import com.faultory.core.save.MapSeenState

/** What the return scene shows: the news of the last finished level and one level it opened. */
data class ReturnScript(
    val finishedLevelId: String,
    val starsBefore: Int,
    val stars: Int,
    /** The belts from the finished level that newly run. */
    val beltIds: Set<String>,
    val unlockedLevelId: String?
)

/**
 * Records [now] as seen and returns the scene that leads there from what was seen before. Null on
 * the first visit ever, and when the last finished level brought nothing new and no level opened.
 * [nextLevelId] is the finished level's recommended successor, shown in preference to other newly
 * unlocked levels.
 */
fun seeMap(
    repository: MapProgressRepository,
    now: MapSeenState,
    lastFinishedLevelId: String?,
    nextLevelId: String?,
    /** The supplying level of each belt, by belt id. */
    beltSuppliers: Map<String, String>
): ReturnScript? {
    val progress = repository.load()
    val seen = progress.seen
    if (seen != now) repository.save(progress.copy(seen = now))
    if (seen == null || lastFinishedLevelId == null) return null

    val starsBefore = seen.stars[lastFinishedLevelId] ?: 0
    val stars = maxOf(starsBefore, now.stars[lastFinishedLevelId] ?: 0)
    val beltIds = (now.startedBeltIds - seen.startedBeltIds)
        .filterTo(mutableSetOf()) { beltSuppliers[it] == lastFinishedLevelId }
    val unlockedIds = now.unlockedLevelIds - seen.unlockedLevelIds
    val unlockedId = nextLevelId?.takeIf { it in unlockedIds } ?: unlockedIds.firstOrNull()
    if (stars == starsBefore && beltIds.isEmpty() && unlockedId == null) return null
    return ReturnScript(lastFinishedLevelId, starsBefore, stars, beltIds, unlockedId)
}

/** What the return scene moves on the screen around it. */
interface ReturnStage {
    /** Brings the level's building to the middle over [seconds]; 0 cuts. */
    fun moveCameraTo(levelId: String, seconds: Float)

    /** Keeps these belts still and empty, and lets every other one run. */
    fun holdBelts(beltIds: Set<String>)
}

/**
 * Sequences the return scene: the camera moves to the finished building, its new stars appear one
 * by one, its new belts start, then the camera glides to the unlocked building, which unlocks. No
 * LibGDX objects, so it runs in tests.
 */
class ReturnScene(private val stage: ReturnStage) {
    private var script: ReturnScript? = null
    private var elapsed = 0f
    private var beltsAt = 0f
    private var glideAt = 0f
    private var unlockAt = 0f
    private var endsAt = 0f
    private var isBeltHeld = false
    private var isGlideDue = false

    val isPlaying: Boolean get() = script != null

    fun start(next: ReturnScript?) {
        if (next == null) return
        script = next
        elapsed = 0f
        beltsAt = MOVE_SECONDS + (next.stars - next.starsBefore) * STAR_SECONDS
        glideAt = beltsAt + if (next.beltIds.isEmpty()) 0f else BELT_SECONDS
        unlockAt = glideAt + MOVE_SECONDS
        endsAt = if (next.unlockedLevelId == null) glideAt + HOLD_SECONDS else unlockAt + UNLOCK_SECONDS
        isBeltHeld = true
        isGlideDue = next.unlockedLevelId != null
        stage.holdBelts(next.beltIds)
        stage.moveCameraTo(next.finishedLevelId, MOVE_SECONDS)
    }

    fun update(deltaSeconds: Float) {
        val playing = script ?: return
        elapsed += deltaSeconds
        if (elapsed >= endsAt) {
            finish(playing)
            return
        }
        if (isBeltHeld && elapsed >= beltsAt) {
            isBeltHeld = false
            stage.holdBelts(emptySet())
        }
        if (isGlideDue && elapsed >= glideAt) {
            isGlideDue = false
            stage.moveCameraTo(requireNotNull(playing.unlockedLevelId), MOVE_SECONDS)
        }
    }

    /** Jumps to the final state; false when nothing was playing. */
    fun skip(): Boolean {
        finish(script ?: return false)
        return true
    }

    /** [card] as the scene shows it now: stars still to come, and a building not yet unlocked. */
    fun shown(card: LevelCard): LevelCard {
        val playing = script ?: return card
        return when (card.levelId) {
            playing.finishedLevelId -> card.copy(stars = starsNow(playing))
            playing.unlockedLevelId ->
                if (elapsed >= unlockAt) card else card.copy(isLocked = true, isRecommended = false)

            else -> card
        }
    }

    /** How far the level's building has unlocked, 0 to 1; null while it is not unlocking. */
    fun unlockProgress(levelId: String): Float? =
        if (script?.unlockedLevelId == levelId && elapsed >= unlockAt) {
            (elapsed - unlockAt) / UNLOCK_SECONDS
        } else {
            null
        }

    /** The first new star shows as the camera lands, each next one a step later. */
    private fun starsNow(playing: ReturnScript): Int {
        if (elapsed < MOVE_SECONDS) return playing.starsBefore
        val appeared = 1 + ((elapsed - MOVE_SECONDS) / STAR_SECONDS).toInt()
        return minOf(playing.stars, playing.starsBefore + appeared)
    }

    private fun finish(playing: ReturnScript) {
        script = null
        stage.holdBelts(emptySet())
        stage.moveCameraTo(playing.unlockedLevelId ?: playing.finishedLevelId, 0f)
    }

    private companion object {
        const val MOVE_SECONDS = 0.8f
        const val STAR_SECONDS = 0.35f
        const val BELT_SECONDS = 0.6f
        const val UNLOCK_SECONDS = 1f
        /** Lets the last change be seen when no building unlocks. */
        const val HOLD_SECONDS = 0.6f
    }
}
