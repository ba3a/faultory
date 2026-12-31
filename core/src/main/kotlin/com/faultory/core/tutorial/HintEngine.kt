package com.faultory.core.tutorial

import com.faultory.core.content.PurchaseOffer
import com.faultory.core.encounters.EventBus
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.ObjectPlacedEvent
import com.faultory.core.encounters.ObjectRotatedEvent
import com.faultory.core.encounters.ObjectSoldEvent
import com.faultory.core.encounters.ObjectUpgradedEvent
import com.faultory.core.encounters.SabotageCommittedEvent
import com.faultory.core.encounters.WorkerAssignedEvent
import com.faultory.core.save.TutorialProgress
import com.faultory.core.save.TutorialProgressRepository
import com.faultory.core.save.update
import com.faultory.core.shop.PlacedShopObject

/**
 * Picks the one hint to show on a level. It follows the event feed, asks the floor and the screen,
 * and never writes to the simulation; nothing in the simulation knows it exists.
 *
 * A hint appears after [HintCatalog.quietSeconds] without useful progress and escalates every
 * [HintCatalog.stepSeconds]. With [isEnabled] off nothing shows, but skills are still learned.
 */
class HintEngine(
    private val catalog: HintCatalog,
    private val world: HintWorld,
    private val ui: HintUiState,
    private val progressRepository: TutorialProgressRepository,
    private val eventBus: EventBus,
    private var isEnabled: Boolean = true
) {
    private val hints = catalog.hints
        .filter { world.levelId in it.levels }
        .sortedByDescending { it.priority }
    private val situations = HintSituations(world, ui)
    private val lessons = SkillLessons(world, ui)
    private var progress = progressRepository.load()

    var activeHint: ActiveHint? = null
        private set

    private var candidate: Pair<HintDefinition, List<HintMark>>? = null
    private var quietSeconds = 0f
    private var shownSeconds = 0f
    private var secondsSinceEvaluation = 0f
    private var isStale = true
    private var lastEngagement = Engagement()

    private val listener: (GameEvent) -> Unit = ::onEvent

    init {
        eventBus.subscribe(listener)
    }

    /** Stops listening; call when the level closes. */
    fun detach() {
        eventBus.unsubscribe(listener)
    }

    /** Never shows the hint [hintId] again. */
    fun silence(hintId: String) {
        updateProgress { it.copy(silencedHintIds = it.silencedHintIds + hintId) }
        hide()
    }

    /** The player changed the hint settings, or replays the tutorial. */
    fun settingsChanged(isEnabled: Boolean) {
        this.isEnabled = isEnabled
        progress = progressRepository.load()
        hide()
    }

    /** [deltaSeconds] is the frame's effective delta. */
    fun update(deltaSeconds: Float) {
        observeUi()
        if (!isEnabled) return

        val isFrozen = ui.isPaused || ui.isModalOpen
        if (!isFrozen) quietSeconds += deltaSeconds
        secondsSinceEvaluation += deltaSeconds
        if (isStale || secondsSinceEvaluation >= EVALUATION_SECONDS) evaluate()

        val due = candidate?.takeIf { quietSeconds > catalog.quietSeconds }
        if (due == null) {
            activeHint = null
            return
        }
        val (hint, marks) = due
        shownSeconds = when {
            activeHint?.hint != hint -> 0f
            isFrozen -> shownSeconds
            else -> shownSeconds + deltaSeconds
        }
        activeHint = ActiveHint(hint, marks, stepFor(hint))
    }

    private fun stepFor(hint: HintDefinition): HintStep {
        // A drag already makes its targets glow, so its hint starts one step later.
        val first = if (hint.gesture == HintGesture.DRAG) HintStep.PULSE else HintStep.GLOW
        val index = first.ordinal + (shownSeconds / catalog.stepSeconds).toInt()
        return HintStep.entries[index.coerceAtMost(HintStep.entries.lastIndex)]
    }

    private fun evaluate() {
        isStale = false
        secondsSinceEvaluation = 0f
        candidate = hints.asSequence()
            .filter(::isOpen)
            .firstNotNullOfOrNull { hint -> situations.marksFor(hint)?.let { hint to it } }
    }

    private fun isOpen(hint: HintDefinition): Boolean =
        hint.id !in progress.silencedHintIds &&
            hint.skill !in progress.learnedSkills &&
            hint.requiredSkill?.let { it in progress.learnedSkills } != false

    /** Learns from the worker menu, and counts a step towards the hinted action as progress. */
    private fun observeUi() {
        val engagement = Engagement(
            card = ui.selectedCard,
            workerId = ui.draggedWorkerId ?: ui.pendingAssignmentWorkerId,
            menuObjectId = ui.menuObjectId
        )
        if (engagement == lastEngagement) return
        val previous = lastEngagement
        lastEngagement = engagement
        isStale = true

        val taken = listOfNotNull(
            engagement.card?.takeIf { it != previous.card }?.let(HintMark::Card),
            engagement.workerId?.takeIf { it != previous.workerId }?.let(HintMark::Placed),
            engagement.menuObjectId?.takeIf { it != previous.menuObjectId }?.let(HintMark::Placed)
        )
        val marks = candidate?.second.orEmpty()
        if (taken.any { it in marks }) restartWait()

        val menuObject = engagement.menuObjectId?.let(world.shopFloor::findObjectById)
        if (menuObject is PlacedShopObject.Worker) learn(listOf(HintSkill.OPEN_WORKER_MENU))
    }

    private fun onEvent(event: GameEvent) {
        if (event.levelId != world.levelId) return
        if (event is SabotageCommittedEvent) situations.isSabotageSeen = true
        learn(lessons.taughtBy(event))
        if (isUsefulProgress(event)) restartWait()
        isStale = true
    }

    private fun isUsefulProgress(event: GameEvent): Boolean =
        event is ObjectPlacedEvent ||
            event is WorkerAssignedEvent ||
            event is ObjectUpgradedEvent ||
            event is ObjectSoldEvent ||
            event is ObjectRotatedEvent

    private fun restartWait() {
        quietSeconds = 0f
        hide()
    }

    private fun hide() {
        activeHint = null
        candidate = null
        isStale = true
    }

    private fun learn(skills: List<HintSkill>) {
        if (progress.learnedSkills.containsAll(skills)) return
        updateProgress { it.copy(learnedSkills = it.learnedSkills + skills) }
    }

    private fun updateProgress(change: (TutorialProgress) -> TutorialProgress) {
        progress = progressRepository.update(change)
    }

    private data class Engagement(
        val card: PurchaseOffer? = null,
        val workerId: String? = null,
        val menuObjectId: String? = null
    )

    private companion object {
        /** Situations search paths, so they are not asked every frame. */
        const val EVALUATION_SECONDS = 0.25f
    }
}
