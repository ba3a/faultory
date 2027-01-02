package com.faultory.core.headless

import com.faultory.core.content.GameContent
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.WaveContent
import com.faultory.core.encounters.EncounterEngine
import com.faultory.core.encounters.EventBus
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.EncounterProgressRepository
import com.faultory.core.save.GameSave
import com.faultory.core.save.InMemoryEncounterProgressRepository
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.save.InMemoryTutorialProgressRepository
import com.faultory.core.save.SaveRepository
import com.faultory.core.save.TutorialProgressRepository
import com.faultory.core.screens.shopfloor.ShiftLifecycleHost
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloorFactory
import com.faultory.core.shop.systems.ChanceOracle
import com.faultory.core.shop.systems.LessonChanceOracle
import com.faultory.core.shop.systems.RandomChanceOracle
import kotlin.random.Random

/**
 * A running game with no screen behind it: the composition root for testing levels, workers and
 * balance numbers from code instead of the LWJGL3 window. Loads [content] once — real `assets/`
 * JSON read through [com.faultory.core.content.FileSystemContentSource], or a driver's own
 * catalog with tuned numbers — and opens levels against it exactly the way
 * [com.faultory.core.screens.BootScreen] does, through [ShopFloorFactory].
 *
 * A headless run never touches the player's real saves: [saveRepository] and
 * [encounterProgressRepository] default to the in-memory implementations in [com.faultory.core.save],
 * the same isolation invariant [com.faultory.core.capture] keeps for capture mode.
 *
 * Implements [ShiftLifecycleHost] because [com.faultory.core.screens.shopfloor.ShiftLifecycleController]
 * needs one; there is no screen to switch, so [openLevel] (the `LevelDefinition` overload) and
 * [openFactoryMap] are no-ops. Call the `String` overload of [openLevel] to actually start a
 * level.
 */
class HeadlessGame(
    val content: GameContent,
    val seed: Long = 0,
    override val saveRepository: SaveRepository = InMemorySaveRepository(),
    encounterProgressRepository: EncounterProgressRepository = InMemoryEncounterProgressRepository(),
    private val chanceOracle: ChanceOracle? = null,
    /** Runs the levels' lessons the way the game does; off so that balance measures plain luck. */
    private val boundedLuck: Boolean = false,
    override val tutorialProgressRepository: TutorialProgressRepository = InMemoryTutorialProgressRepository()
) : ShiftLifecycleHost {
    val eventBus: EventBus = EventBus()

    override val levelIds: List<String> = content.levelCatalog.levels.map { it.id }

    private val encounterEngine: EncounterEngine = EncounterEngine(
        encounterCatalog = content.encounterCatalog,
        conditionLibrary = content.conditionLibrary,
        progressRepository = encounterProgressRepository,
        saveRepository = saveRepository,
        eventBus = eventBus,
        levelIds = levelIds
    )

    /** Accumulated [com.faultory.core.encounters.GameEvent] counters, live across every level opened. */
    val encounterProgress: EncounterProgress get() = encounterEngine.progress

    override fun openLevel(level: LevelDefinition) {
        // No screen to switch to headless - call openLevel(levelId) for a fresh HeadlessLevelSession.
    }

    override fun openFactoryMap() {
        // No map screen headless.
    }

    /**
     * Opens [levelId] and returns a fresh [HeadlessLevelSession], creating its save when this is
     * the first time the level has been opened — mirrors [com.faultory.core.FaultoryGame.loadOrCreateLevelSave].
     */
    fun openLevel(levelId: String): HeadlessLevelSession {
        val level = content.levelCatalog.levels.firstOrNull { it.id == levelId }
            ?: error("Unknown level '$levelId'")
        val blueprint = content.blueprintFor(level)
        requireVisitors(level, blueprint)
        val save = saveRepository.load(level.id) ?: GameSave.forLevel(
            slotId = level.id,
            shopId = blueprint.id,
            unlockedWorkerIds = level.availableWorkerIds,
            unlockedMachineIds = level.availableMachineIds,
            startingCash = level.startingCash
        ).also(saveRepository::save)

        encounterEngine.currentLevelId = level.id
        encounterEngine.currentPlacedObjects = null

        val random = Random(seed)
        val events = ShopFloorEvents(eventBus) { level.id }
        val lesson = if (boundedLuck) tutorialProgressRepository.load().activeLesson(level, save) else null
        val shopFloor = ShopFloorFactory.forLevel(
            level = level,
            shopCatalog = content.shopCatalog,
            blueprint = blueprint,
            save = save,
            saveRepository = saveRepository,
            conditionLibrary = content.conditionLibrary,
            random = random,
            chanceOracle = LessonChanceOracle.over(
                delegate = chanceOracle ?: RandomChanceOracle(random),
                lesson = lesson,
                events = events,
                saved = save.activeShift.floor.lesson
            ),
            events = events,
            visitorCatalog = content.visitorCatalog,
            interactionCatalogProvider = { content.interactionCatalog },
            levelIds = levelIds
        )
        encounterEngine.currentPlacedObjects = shopFloor.placedObjects

        return HeadlessLevelSession(
            host = this,
            level = level,
            shopFloor = shopFloor,
            initialSave = save,
            events = events,
            seed = seed
        )
    }

    /** The game leaves out a visitor it cannot bring; a run that measures a level must not. */
    private fun requireVisitors(level: LevelDefinition, blueprint: ShopBlueprint) {
        for (wave in level.waves) when (val waveContent = wave.content) {
            is WaveContent.MachineUpdate -> Unit
            is WaveContent.Visitors -> for (group in waveContent.groups) {
                val place = "Wave '${wave.id}' of level '${level.id}'"
                val visitor = content.visitorCatalog.visitors.firstOrNull { it.id == group.kindId }
                    ?: error("$place names the unknown visitor '${group.kindId}'")
                check(content.shopCatalog.workers.any { it.id == visitor.workerId }) {
                    "$place brings '${visitor.id}', whose worker '${visitor.workerId}' is unknown"
                }
                check(blueprint.doors.any { it.id == group.doorId }) {
                    "$place brings '${visitor.id}' through the unknown door '${group.doorId}'"
                }
            }
        }
    }
}
