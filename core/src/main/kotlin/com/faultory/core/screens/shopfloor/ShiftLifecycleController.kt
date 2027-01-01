package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.WorkerProfile
import com.faultory.core.encounters.LevelCompletedEvent
import com.faultory.core.encounters.PrepEndCause
import com.faultory.core.encounters.PrepEndedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.WorkforceReplacedEvent
import com.faultory.core.factorymap.FactoryMetrics
import com.faultory.core.save.CompletedRunStats
import com.faultory.core.save.GameSave
import com.faultory.core.save.update
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.PurchaseResult
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.systems.ProductionDayDirector
import kotlin.math.floor

class ShiftLifecycleController(
    private val host: ShiftLifecycleHost,
    private val level: LevelDefinition,
    val nextLevel: LevelDefinition?,
    private val shopFloor: ShopFloor,
    private val workerProfilesById: Map<String, WorkerProfile>,
    initialSave: GameSave,
    private val events: ShopFloorEvents = ShopFloorEvents(),
    private val stepSeconds: Float = GameConfig.simulationStepSeconds
) {
    val dayDirector = ProductionDayDirector(
        shiftLengthSeconds = shopFloor.blueprint.shiftLengthSeconds,
        starThresholds = level.starThresholds,
        qualityThresholdPercent = shopFloor.blueprint.qualityThresholdPercent,
        initial = initialSave.activeShift.day,
        targetProductIds = level.targetProductIds
    )

    var currentSave: GameSave = initialSave
        private set

    var isShiftEnded: Boolean = false
        private set

    /** True when the shift ended here, and not in a run that is only opened again. */
    var hasNewResults: Boolean = false
        private set

    /** Not saved. While true [tick] runs nothing; commands still work. */
    var isPaused: Boolean = false
        private set

    private var autosaveElapsedSeconds = 0f
    private var persistOnHide = true
    private var dirty = false

    /** Real time fed to [tick] that hasn't yet accumulated to a whole [stepSeconds] slice. */
    private var accumulator: Double = 0.0
    private val stepSecondsDouble: Double = stepSeconds.toDouble()

    /** Sub-steps the most recent [tick] ran — exposed for the fixed-step regression test. */
    internal var lastTickSubStepCount: Int = 0
        private set

    /** The one way a shift leaves prep and its clock starts; does nothing once it has. */
    fun startShift(cause: PrepEndCause = PrepEndCause.BUTTON) {
        if (isShiftEnded || dayDirector.hasStarted) return
        dayDirector.start()
        events.publish { PrepEndedEvent(cause = cause, levelId = it) }
        markDirty()
    }

    /** The one purchase path of the screen and a headless run; a bought unit is no longer new. */
    fun purchaseAndPlace(kind: PlacedShopObjectKind, catalogId: String, tile: TileCoordinate): PurchaseResult {
        val result = shopFloor.purchaseAndPlace(kind, catalogId, tile, workerProfilesById)
        if (result is PurchaseResult.Success) {
            markDirty()
            recordUsed(catalogId)
        }
        return result
    }

    private fun recordUsed(catalogId: String) {
        val repository = host.tutorialProgressRepository
        if (catalogId in repository.load().usedUnitIds) return
        repository.update { it.copy(usedUnitIds = it.usedUnitIds + catalogId) }
    }

    /** What selling [objectId] pays in the current phase; null when it cannot be sold. */
    fun saleQuote(objectId: String): Int? = shopFloor.saleQuote(objectId, dayDirector.hasStarted)

    /** The one sale path of the screen and a headless run; returns what it paid. */
    fun sell(objectId: String): Int? =
        shopFloor.sell(objectId, dayDirector.hasStarted)?.also { markDirty() }

    fun repair(machineId: String): Boolean = shopFloor.repair(machineId).also { if (it) markDirty() }

    fun putOnCostume(workerId: String, costumeId: String): Boolean =
        shopFloor.putOnCostume(workerId, costumeId).also { if (it) markDirty() }

    fun takeOffCostume(workerId: String): Boolean =
        shopFloor.takeOffCostume(workerId).also { if (it) markDirty() }

    fun togglePause() {
        if (isShiftEnded) return
        isPaused = !isPaused
    }

    /** The screen is going away: pause does not outlive it, and unsaved progress is written. */
    fun leave() {
        isPaused = false
        persistIfNeededOnHide()
    }

    /**
     * Slices [frameDelta] into fixed [stepSeconds] steps so a hitch (GC pause, alt-tab, a
     * breakpoint) steps the simulation smoothly instead of one large [ShopFloor.update] burst.
     * Each step still clamps to the shift's remaining time, exactly like the single step this
     * replaces. During prep the steps run while the clock stands still.
     *
     * Returns the shift-clock progress.
     */
    fun tick(frameDelta: Float): Float {
        if (isShiftEnded || isPaused) {
            lastTickSubStepCount = 0
            return 0f
        }
        val elapsedBefore = dayDirector.elapsedSeconds
        accumulator += frameDelta.toDouble()
        val wholeSteps = floor(accumulator / stepSecondsDouble + STEP_COUNT_EPSILON)
            .toInt()
            .coerceAtLeast(0)

        var consumedSteps = 0
        while (consumedSteps < wholeSteps) {
            val remaining = (shopFloor.blueprint.shiftLengthSeconds - dayDirector.elapsedSeconds)
                .coerceAtLeast(0f)
            if (remaining <= 0f) {
                break
            }
            stepOnce(minOf(remaining, stepSeconds))
            consumedSteps++
        }

        accumulator -= consumedSteps * stepSecondsDouble
        if (consumedSteps < wholeSteps) {
            // Shift ended before every computed whole step ran — the rest was real time beyond
            // the shift, not a sub-step remainder worth carrying into a shift that's over.
            accumulator = 0.0
        }
        lastTickSubStepCount = consumedSteps
        return dayDirector.elapsedSeconds - elapsedBefore
    }

    /** One fixed simulation step: schedule tick, shipment drain, day-director advance, autosave accrual. */
    private fun stepOnce(deltaSeconds: Float) {
        shopFloor.update(deltaSeconds, workerProfilesById, dayDirector.hasStarted)
        if (shopFloor.consumeProductionStart()) {
            startShift(PrepEndCause.PRODUCTION)
        }
        // ConveyorSystem publishes the shipment on the bus as it happens; this drain is only the
        // day's tally.
        for (shipment in shopFloor.consumeShipmentEvents()) {
            dayDirector.recordShipment(shipment.productId, shipment.faultReason)
            dirty = true
        }
        dayDirector.update(deltaSeconds)
        dirty = true
        autosaveElapsedSeconds += deltaSeconds
        if (autosaveElapsedSeconds >= GameConfig.autosaveIntervalSeconds) {
            if (dirty) {
                persist()
            }
            autosaveElapsedSeconds = 0f
        }
    }

    fun finalizeIfNeeded(): Boolean {
        if (isShiftEnded || !dayDirector.isShiftComplete) {
            return false
        }
        isShiftEnded = true
        isPaused = false
        // A finished shift opened again shows its saved results; it is no new completion.
        if (dayDirector.isCompletionReported) return true
        dayDirector.markCompletionReported()
        hasNewResults = true
        val stats = dayDirector.completedRunStats(shopFloor.staffing())
        val workforceReplaced = replacesWorkers(stats)
        currentSave = currentSave.copy(
            lastCompletedRun = stats,
            bestStars = maxOf(currentSave.bestStars, stats.starsEarned),
            lastPassedAtEpochMillis =
                if (stats.passed) stats.completedAtEpochMillis else currentSave.lastPassedAtEpochMillis
        )
        persist()
        // Published after the save, so whatever reads the factory on these events sees this run.
        if (workforceReplaced) events.publish { WorkforceReplacedEvent(levelId = it) }
        events.publish {
            LevelCompletedEvent(levelId = it, starsEarned = stats.starsEarned, passed = stats.passed)
        }
        if (stats.passed) endRestartedLesson()
        return true
    }

    /** Whether [stats] replacing this level's last run swaps people for machines factory-wide. */
    private fun replacesWorkers(stats: CompletedRunStats): Boolean {
        val others = host.levelIds.filter { it != level.id }
            .mapNotNull { host.saveRepository.load(it)?.lastCompletedRun }
        val before = FactoryMetrics(others + listOfNotNull(currentSave.lastCompletedRun))
        return FactoryMetrics(others + stats).replacedWorkersSince(before)
    }

    private fun endRestartedLesson() {
        val repository = host.tutorialProgressRepository
        if (level.id !in repository.load().restartedLessonLevelIds) return
        repository.update { it.copy(restartedLessonLevelIds = it.restartedLessonLevelIds - level.id) }
    }

    fun markDirty() {
        dirty = true
    }

    fun persist() {
        currentSave = currentSave.copy(
            activeShift = currentSave.activeShift.copy(
                day = dayDirector.snapshot(),
                floor = shopFloor.snapshot()
            )
        )
        host.saveRepository.save(currentSave)
        dirty = false
    }

    fun persistIfNeededOnHide() {
        if (persistOnHide && dirty) {
            persist()
        }
    }

    fun replayLevel() {
        currentSave = currentSave.resetForReplay(shopFloor.blueprint.id, level.startingCash)
        host.saveRepository.save(currentSave)
        dirty = false
        persistOnHide = false
        host.openLevel(level)
    }

    fun openNextLevel() {
        val recommendedLevel = nextLevel ?: return
        persist()
        host.openLevel(recommendedLevel)
    }

    fun returnToFactoryMap() {
        persist()
        host.openFactoryMap()
    }

    private companion object {
        /**
         * Nudges the whole-step count up when the accumulator sits a hair under an exact multiple
         * of [stepSecondsDouble]. [stepSeconds] is a `Float` (from [GameConfig.simulationStepSeconds]
         * or [com.faultory.core.capture.CaptureRuntime.fixedDeltaSeconds]); widening an
         * already-Float32-rounded constant to `Double` does not recover the precision lost in that
         * rounding — `1f/60f` widened to `Double` is ~4.7e-9 above the true 1/60, so a 3.0 s
         * accumulator (`tick(3f)`) would floor to 179 steps, one short of 180, without this.
         * Value is ~50x below the 0.5 threshold that could falsely swallow a genuine partial-step
         * remainder, and ~8x above the worst rounding shortfall measured up to several hundred
         * accumulated seconds (this game's longest shift is 180 s) — and is provably irrelevant to
         * capture's byte-identical guarantee, since there `accumulator / stepSecondsDouble` is the
         * same `Float` value divided by itself: exactly `1.0` regardless of epsilon.
         */
        const val STEP_COUNT_EPSILON = 1e-2
    }
}
