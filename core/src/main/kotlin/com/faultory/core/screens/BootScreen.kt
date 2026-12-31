package com.faultory.core.screens

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.ScreenAdapter
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.ScreenUtils
import com.badlogic.gdx.utils.viewport.FitViewport
import com.faultory.core.FaultoryGame
import com.faultory.core.assets.AssetPaths
import com.faultory.core.capture.CaptureRuntime
import com.faultory.core.config.CaptureMode
import com.faultory.core.config.GameConfig
import com.faultory.core.content.LevelCatalog
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.ShopCatalog
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.graphics.SkinDefinition
import com.faultory.core.graphics.SkinReferences
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloorFactory
import com.faultory.core.shop.systems.LessonChanceOracle
import com.faultory.core.shop.systems.RandomChanceOracle
import com.faultory.core.theme.skinIds

class BootScreen(
    private val game: FaultoryGame,
    private val level: LevelDefinition? = null
) : ScreenAdapter() {
    private val viewport = FitViewport(GameConfig.virtualWidth, GameConfig.virtualHeight)
    private var transitioned = false
    private var phase = BootPhase.SKIN_DEFINITIONS

    override fun show() {
        viewport.update(Gdx.graphics.width, Gdx.graphics.height, true)
    }

    override fun resize(width: Int, height: Int) {
        viewport.update(width, height, true)
    }

    override fun render(delta: Float) {
        ScreenUtils.clear(game.colors { boot.clear })

        val done = game.assetManager.update()
        if (game.factoryMapFailure.cause != null) {
            drawFailure(Messages.format(UiMessageKey.BOOT_FACTORY_MAP_BROKEN, game.factoryMapFailure.path))
            return
        }
        drawProgress(game.assetManager.progress)

        if (done && !transitioned) {
            // Skin JSON names the atlas it needs, and a blueprint names the belt and scenery skins
            // it needs, so each is discovered one loading pass after the asset that referenced it.
            when (phase) {
                BootPhase.SKIN_DEFINITIONS -> {
                    enqueueLevelSkinDefinitions()
                    phase = BootPhase.ATLASES
                    return
                }

                BootPhase.ATLASES -> {
                    enqueueAtlases()
                    phase = BootPhase.TRANSITION
                    return
                }

                BootPhase.TRANSITION -> Unit
            }
            transitioned = true
            if (level == null) {
                openInitialScreen()
            } else {
                game.changeScreen { shopFloorScreenOf(level) }
            }
        }
    }

    /**
     * The normal boot's destination is the factory map, unless `-Dfaultory.capture.level` names a
     * level to jump straight into - see the "Capture mode" section of CLAUDE.md. Level-lock checks
     * are bypassed here: a tainted run's progress does not count towards unlocking anything anyway.
     */
    private fun openInitialScreen() {
        val settings = CaptureMode.settings
        val captureLevelId = settings.levelId?.takeIf { settings.isActive }
        if (captureLevelId == null) {
            game.openMainMenu()
            return
        }
        val captureLevel = game.assetManager.get(AssetPaths.levelCatalog, LevelCatalog::class.java)
            .levels.firstOrNull { it.id == captureLevelId }
        if (captureLevel == null) {
            Gdx.app?.error(
                LOG_TAG,
                "Capture level '$captureLevelId' not found in level catalog; opening the factory map."
            )
            game.openFactoryMap()
            return
        }
        game.openLevel(captureLevel)
    }

    private fun enqueueLevelSkinDefinitions() {
        val assetManager = game.assetManager
        val scenery = game.sceneryContent()
        val mapSkinIds = SkinReferences.referencedMapSkinIds(factoryMap(), scenery)
        val levelSkinIds = levelBlueprint()?.let { SkinReferences.referencedLevelSkinIds(it, scenery) }.orEmpty()
        val sharedSkinIds = game.colors.theme.art.skinIds() + game.effectCatalog().skinIds()
        (mapSkinIds + levelSkinIds + sharedSkinIds).distinct().forEach { skinId ->
            val path = AssetPaths.skinPath(skinId)
            if (assetManager.isLoaded(path)) return@forEach
            if (!Gdx.files.internal(path).exists()) return@forEach
            assetManager.load(path, SkinDefinition::class.java)
        }
    }

    private fun factoryMap(): FactoryMap = game.assetManager.get(AssetPaths.factoryMap, FactoryMap::class.java)

    private fun levelBlueprint(): ShopBlueprint? {
        val assetPath = level?.shopAssetPath ?: return null
        if (!game.assetManager.isLoaded(assetPath)) return null
        return game.assetManager.get(assetPath, ShopBlueprint::class.java)
    }

    private fun enqueueAtlases() {
        val assetManager = game.assetManager
        val definitionLookup = { skinId: String ->
            val path = AssetPaths.skinPath(skinId)
            if (assetManager.isLoaded(path)) {
                assetManager.get(path, SkinDefinition::class.java)
            } else {
                null
            }
        }
        val atlasPaths = buildList {
            if (assetManager.isLoaded(AssetPaths.shopCatalog)) {
                val catalog = assetManager.get(AssetPaths.shopCatalog, ShopCatalog::class.java)
                addAll(SkinReferences.referencedAtlasPaths(catalog, definitionLookup))
            }
            addAll(SkinReferences.referencedAtlasPaths(factoryMap(), game.sceneryContent(), definitionLookup))
            addAll(SkinReferences.atlasPathsFor(game.colors.theme.art.skinIds(), definitionLookup))
            addAll(SkinReferences.atlasPathsFor(game.effectCatalog().skinIds(), definitionLookup))
            levelBlueprint()?.let { blueprint ->
                addAll(SkinReferences.referencedAtlasPaths(blueprint, game.sceneryContent(), definitionLookup))
            }
        }.distinct()
        atlasPaths.forEach { atlasPath ->
            if (assetManager.isLoaded(atlasPath)) return@forEach
            if (!Gdx.files.internal(atlasPath).exists()) {
                Gdx.app?.error(LOG_TAG, "Atlas '$atlasPath' referenced in skin JSON not found on disk; renderer will fall back to shapes.")
                return@forEach
            }
            assetManager.load(atlasPath, TextureAtlas::class.java)
        }
    }

    private fun shopFloorScreenOf(level: LevelDefinition): ShopFloorScreen {
        val shopCatalog = game.assetManager.get(AssetPaths.shopCatalog, ShopCatalog::class.java)
        val levelCatalog = game.assetManager.get(AssetPaths.levelCatalog, LevelCatalog::class.java)
        val nextLevel = level.recommendedNextLevelId?.let { nextId ->
            levelCatalog.levels.firstOrNull { it.id == nextId }
        }
        val shopBlueprint = game.assetManager.get(level.shopAssetPath, ShopBlueprint::class.java)
        val save = game.loadOrCreateLevelSave(
            slotId = level.id,
            shopId = shopBlueprint.id,
            unlockedWorkerIds = level.availableWorkerIds,
            unlockedMachineIds = level.availableMachineIds,
            startingCash = level.startingCash
        )
        val conditionLibrary = if (game.assetManager.isLoaded(AssetPaths.conditionLibrary)) {
            game.assetManager.get(AssetPaths.conditionLibrary, ConditionLibrary::class.java)
        } else ConditionLibrary()
        val events = ShopFloorEvents(game.eventBus) { level.id }
        val lesson = game.tutorialProgressRepository.load().activeLesson(level, save)
        val captureRuntime = CaptureRuntime.forLevel(level.id) { random ->
            LessonChanceOracle.over(RandomChanceOracle(random), lesson, events, save.activeShift.floor.lesson)
        }
        val shopFloor = ShopFloorFactory.forLevel(
            level = level,
            shopCatalog = shopCatalog,
            blueprint = shopBlueprint,
            save = save,
            saveRepository = game.saveRepository,
            conditionLibrary = conditionLibrary,
            random = captureRuntime.simulationRandom,
            chanceOracle = captureRuntime.chanceOracle,
            events = events,
            cleanerSpawnGateOverride = captureRuntime.cleanerSpawnGate,
            visitorCatalog = game.visitorCatalog(),
            interactionCatalogProvider = game::interactionCatalog,
            levelIds = game.levelIds
        )

        return ShopFloorScreen(game, level, nextLevel, shopFloor, save, shopCatalog, captureRuntime)
    }

    private fun drawFailure(message: String) {
        viewport.apply()
        val batch = game.renderContext.spriteBatch
        batch.projectionMatrix = viewport.camera.combined
        batch.begin()
        game.renderContext.uiFont.draw(
            batch,
            message,
            FAILURE_MARGIN,
            GameConfig.virtualHeight / 2f,
            GameConfig.virtualWidth - 2 * FAILURE_MARGIN,
            Align.center,
            true
        )
        batch.end()
    }

    private fun drawProgress(progress: Float) {
        viewport.apply()
        val renderer = game.renderContext.shapeRenderer
        renderer.projectionMatrix = viewport.camera.combined

        val barWidth = 480f
        val barHeight = 16f
        val x = (GameConfig.virtualWidth - barWidth) / 2f
        val y = (GameConfig.virtualHeight - barHeight) / 2f

        renderer.begin(ShapeRenderer.ShapeType.Filled)
        renderer.color = game.colors { boot.progressBackground }
        renderer.rect(x, y, barWidth, barHeight)
        renderer.color = game.colors { boot.progressFill }
        renderer.rect(x, y, barWidth * progress.coerceIn(0f, 1f), barHeight)
        renderer.end()

        renderer.begin(ShapeRenderer.ShapeType.Line)
        renderer.color = game.colors { boot.progressBorder }
        renderer.rect(x, y, barWidth, barHeight)
        renderer.end()
    }

    private companion object {
        const val LOG_TAG = "BootScreen"
        const val FAILURE_MARGIN = 80f
    }

    private enum class BootPhase {
        SKIN_DEFINITIONS,
        ATLASES,
        TRANSITION
    }
}
