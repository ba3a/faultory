package com.faultory.core.screens

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputMultiplexer
import com.badlogic.gdx.ScreenAdapter
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.ScreenUtils
import com.badlogic.gdx.utils.viewport.FitViewport
import com.faultory.core.FaultoryGame
import com.faultory.core.assets.AssetPaths
import com.faultory.core.capture.CaptureRuntime
import com.faultory.core.capture.mapVisitNumberFor
import com.faultory.core.config.GameConfig
import com.faultory.core.content.LevelCatalog
import com.faultory.core.content.ShopCatalog
import com.faultory.core.factorymap.BuildingStatus
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.FactoryMapScene
import com.faultory.core.factorymap.LevelStatusResolver
import com.faultory.core.factorymap.wallOpenings
import com.faultory.core.graphics.SkinFrameLookup
import com.faultory.core.i18n.LocaleManager
import com.faultory.core.save.MapSeenState
import com.faultory.core.scenery.SceneryLayout
import com.faultory.core.screens.factorymap.FactoryMapController
import com.faultory.core.screens.factorymap.FactoryMapInput
import com.faultory.core.screens.factorymap.MapActions
import com.faultory.core.screens.factorymap.MapArt
import com.faultory.core.screens.factorymap.MapCardLayer
import com.faultory.core.screens.factorymap.MapConfirmationLayer
import com.faultory.core.screens.factorymap.MapControl
import com.faultory.core.screens.factorymap.MapControlsLayer
import com.faultory.core.screens.factorymap.MapGraphics
import com.faultory.core.screens.factorymap.MapHighlightLayer
import com.faultory.core.screens.factorymap.MapHud
import com.faultory.core.screens.factorymap.MapLabelLayer
import com.faultory.core.screens.factorymap.MapLayout
import com.faultory.core.screens.factorymap.MapRenderContext
import com.faultory.core.screens.factorymap.MapSceneLayer
import com.faultory.core.screens.factorymap.MapSceneState
import com.faultory.core.screens.factorymap.MapSignLayer
import com.faultory.core.screens.factorymap.MapTarget
import com.faultory.core.screens.factorymap.ReturnScene
import com.faultory.core.screens.factorymap.ReturnStage
import com.faultory.core.screens.factorymap.cardTextOf
import com.faultory.core.screens.factorymap.centerX
import com.faultory.core.screens.factorymap.centerY
import com.faultory.core.screens.factorymap.levelCards
import com.faultory.core.screens.factorymap.mapBeltTiles
import com.faultory.core.screens.factorymap.plotActorAt
import com.faultory.core.screens.factorymap.seeMap
import com.faultory.core.screens.factorymap.startNewRun
import com.faultory.core.screens.worldview.AllVisible
import com.faultory.core.screens.worldview.CameraBounds
import com.faultory.core.screens.worldview.CameraGate
import com.faultory.core.screens.worldview.CameraInput
import com.faultory.core.screens.worldview.CameraRig
import com.faultory.core.screens.worldview.CameraShot
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.GatedLayer
import com.faultory.core.screens.worldview.LayerView
import com.faultory.core.screens.worldview.PanKeys
import com.faultory.core.screens.worldview.PlayWindow
import com.faultory.core.screens.worldview.PointerState
import com.faultory.core.screens.worldview.TerrainRenderer
import com.faultory.core.screens.worldview.WallRenderer
import com.faultory.core.tutorial.TutorialSettings

/**
 * The whole factory: each level is a building, picked and started here. Built afresh each time the
 * map opens, so it shows the saves as they stand.
 */
class FactoryMapScreen(
    private val game: FaultoryGame,
    private val captureRuntime: CaptureRuntime = CaptureRuntime.forLevel(null)
) : ScreenAdapter() {
    private val uiViewport = FitViewport(GameConfig.virtualWidth, GameConfig.virtualHeight)
    private val worldCamera = OrthographicCamera()
    private val worldViewport = FitViewport(GameConfig.virtualWidth, GameConfig.virtualHeight, worldCamera)

    private val map = game.assetManager.get(AssetPaths.factoryMap, FactoryMap::class.java)
    private val levels = game.assetManager.get(AssetPaths.levelCatalog, LevelCatalog::class.java).levels
    private val levelsById = levels.associateBy { it.id }
    private val layout = MapLayout.of(map, levels.map { it.id })
    private val camera = CameraRig(
        CameraBounds.of(map.camera, PlayWindow(0f, GameConfig.virtualWidth, 0f, GameConfig.virtualHeight))
    )
    private val pointerState = PointerState(uiViewport, worldViewport, camera.bounds)

    // A preset applies only to a capture run: hiding the card drops the confirmations, which must
    // never happen against the player's saves.
    private val chromeVisibility = if (captureRuntime.isActive) captureRuntime.chromeVisibility else AllVisible

    private val tutorialSettings = TutorialSettings(game.preferencesRepository, game.tutorialProgressRepository)
    private var hintsEnabled = tutorialSettings.hintsEnabled
    private var replayedMessageSeconds = 0f

    private val actions = object : MapActions {
        override fun openLevel(levelId: String) {
            game.openLevel(levelsById.getValue(levelId))
        }

        override fun restartLevel(levelId: String) {
            startNewRun(game.saveRepository, levelsById.getValue(levelId))
            openLevel(levelId)
        }

        override fun followLevel(levelId: String) {
            hud.follow(levelId)
        }

        override fun clicked(target: MapTarget) {
            scene.clicked(
                when (target) {
                    is MapTarget.Level -> buildingIds[target.levelId] ?: target.levelId
                    is MapTarget.Prop -> target.propId
                    is MapTarget.Actor -> target.actorId
                }
            )
        }

        override fun cardOpened() {
            val clicked = input.isClicking
            hud.cardOpened(pointerState.uiX.takeIf { clicked }, pointerState.uiY.takeIf { clicked })
        }
    }

    private val buildingIds = map.buildings.associate { it.levelId to it.id }
    private val controller: FactoryMapController
    private val focusLevelId: String?
    private val scene: FactoryMapScene

    /** What the player now sees of their results, and the successor of the last finished level. */
    private val seenState: MapSeenState
    private val lastFinishedLevelId: String?

    private val returnScene = ReturnScene(timing = map.returnScene, stage = object : ReturnStage {
        override fun moveCameraTo(levelId: String, seconds: Float) {
            glideTo(levelId, seconds)
        }

        override fun holdBelts(beltIds: Set<String>) {
            scene.holdBelts(beltIds)
        }
    })

    init {
        val context = game.buildEvaluationContext(levelId = null)
        val status = LevelStatusResolver.resolve(levels, context)
        focusLevelId = status.recommendedLevelId ?: status.lastFinishedLevelId
        scene = FactoryMapScene(
            map = map,
            levels = levels,
            context = { game.buildEvaluationContext(levelId = null) },
            events = game.eventBus,
            visitNumber = mapVisitNumberFor(captureRuntime.settings, game.mapProgressRepository)
        )
        lastFinishedLevelId = status.lastFinishedLevelId
        seenState = MapSeenState(
            stars = status.levels.filter { it.stars > 0 }.associate { it.levelId to it.stars },
            startedBeltIds = map.belts.filter { scene.isRunning(it.id) }.mapTo(mutableSetOf()) { it.id },
            unlockedLevelIds = status.levels.filter { it.status != BuildingStatus.LOCKED }
                .mapTo(mutableSetOf()) { it.levelId }
        )
        controller = FactoryMapController(
            layout = layout,
            cards = levelCards(status, context::levelSave),
            propTextIds = map.props.mapNotNull { prop -> prop.textId?.let { prop.id to it } }.toMap(),
            focusLevelId = focusLevelId,
            actions = actions,
            visibility = chromeVisibility
        )
    }

    private val titleGlyphs = GlyphLayout()
    private val hud = MapHud(
        controller = controller,
        layout = layout,
        camera = camera,
        visibility = chromeVisibility,
        cardText = { card -> cardTextOf(card, controller::levelCard) },
        textHeight = { text, width ->
            titleGlyphs
                .apply { setText(game.renderContext.uiFont, text, game.colors { map.text }, width, Align.left, true) }
                .height
        }
    )
    private val input = FactoryMapInput(
        controller = controller,
        layout = layout,
        hud = hud,
        pointerState = pointerState,
        onControl = ::press,
        actorAt = { x, y -> plotActorAt(scene.actors, x, y) },
        isPropShown = scene::isPropVisible,
        returnScene = returnScene
    )
    private val cameraInput = CameraInput(
        camera = camera,
        pointerState = pointerState,
        gate = object : CameraGate {
            override val acceptsInput: Boolean get() = controller.confirmation == null
            override val isPressReserved: Boolean get() = false
            override fun onCameraInput() {
                controller.closeCard()
            }
        },
        panKeys = PanKeys.WASD
    )
    private val inputProcessor = InputMultiplexer().apply {
        captureRuntime.input?.let { addProcessor(it) }
        addProcessor(input)
        addProcessor(cameraInput)
    }

    private val frameLookup = SkinFrameLookup(game.skinRegistry::atlas)
    private val sceneryContent = game.sceneryContent()
    private val sceneryLayout = SceneryLayout.build(
        spec = map.scenery,
        floor = map.grounds,
        openings = map.wallOpenings(),
        content = sceneryContent,
        extent = camera.bounds.sceneryExtent(camera.zoomLadder)
    )

    /** GL resources and the context that draws with them, for as long as the screen shows. */
    private var renderContext: MapRenderContext? = null

    private val groundView = LayerView(listOf(TerrainRenderer(sceneryLayout, sceneryContent.tiles.tiles)))
    private val wallView = LayerView(listOf(
        WallRenderer(sceneryLayout, sceneryContent.walls.walls, game.colors { scenery.wall })
    ))
    private val sceneView = LayerView(
        listOf(
            MapSceneLayer(
                layout = layout,
                beltTiles = mapBeltTiles(map.belts),
                state = MapSceneState(scene, controller, returnScene),
                visibility = chromeVisibility,
                art = MapArt(
                    definitionLookup = game.skinRegistry::get,
                    frameLookup = frameLookup,
                    productSkins = game.assetManager.get(AssetPaths.shopCatalog, ShopCatalog::class.java)
                        .products.associate { it.id to it.skin }
                )
            )
        )
    )
    private val signView = LayerView(
        listOf(
            GatedLayer(MapSignLayer(layout, controller, returnScene), ChromeElement.MAP_LABELS, chromeVisibility),
            GatedLayer(MapHighlightLayer(layout, controller), ChromeElement.HOVER_HIGHLIGHTS, chromeVisibility)
        )
    )

    // Views of their own: a view draws all fills before any text, so one view would print a
    // label over the card and the card's text over the confirmation.
    private val labelView = LayerView(
        listOf(GatedLayer(MapLabelLayer(layout, controller, hud), ChromeElement.MAP_LABELS, chromeVisibility))
    )
    private val cardView = LayerView(
        listOf(GatedLayer(MapCardLayer(hud), ChromeElement.MAP_CARD, chromeVisibility))
    )
    private val controlsView = LayerView(
        listOf(
            GatedLayer(
                MapControlsLayer({ hintsEnabled }, { replayedMessageSeconds > 0f }),
                ChromeElement.MAP_CONTROLS,
                chromeVisibility
            )
        )
    )
    private val confirmationView = LayerView(
        listOf(GatedLayer(MapConfirmationLayer(controller), ChromeElement.MAP_CARD, chromeVisibility))
    )

    override fun show() {
        layout.unplacedLevelIds.forEach { levelId ->
            Gdx.app.error(LOG_TAG, "Level '$levelId' has no building on the factory map; drawn as a rectangle.")
        }
        renderContext = MapRenderContext(
            shapeRenderer = game.renderContext.shapeRenderer,
            spriteBatch = game.renderContext.spriteBatch,
            font = game.renderContext.uiFont,
            frameLookup = frameLookup,
            skinRegistry = game.skinRegistry,
            colors = game.colors,
            art = game.interfaceArt()
        )
        updateViewports(Gdx.graphics.width, Gdx.graphics.height)
        val script = seeMap(
            repository = game.mapProgressRepository,
            now = seenState,
            lastFinishedLevelId = lastFinishedLevelId,
            nextLevelId = lastFinishedLevelId?.let { levelsById[it]?.recommendedNextLevelId },
            beltSuppliers = map.belts.associate { it.id to it.fromLevelId }
        )
        if (script == null) focusLevelId?.let { glideTo(it, 0f) } else returnScene.start(script)
        applyCameraPose()
        scene.open()
        Gdx.input.inputProcessor = inputProcessor
    }

    override fun hide() {
        scene.close()
        cameraInput.clear()
        renderContext?.graphics?.dispose()
        renderContext = null
        if (Gdx.input.inputProcessor === inputProcessor) {
            Gdx.input.inputProcessor = null
        }
    }

    override fun resize(width: Int, height: Int) {
        updateViewports(width, height)
    }

    override fun render(delta: Float) {
        val context = renderContext ?: return
        val effectiveDelta = captureRuntime.fixedDeltaSeconds ?: delta.coerceAtMost(MAX_FRAME_DELTA_SECONDS)
        controller.update(effectiveDelta)
        scene.update(effectiveDelta)
        returnScene.update(effectiveDelta)
        replayedMessageSeconds = (replayedMessageSeconds - effectiveDelta).coerceAtLeast(0f)
        camera.update(effectiveDelta)
        applyCameraPose()
        hud.update()
        if (camera.moved) {
            pointerState.refresh()
            input.refreshHover()
        }
        camera.writeVisibleWorld(context.visibleWorld)
        context.delta = effectiveDelta
        context.art.update(effectiveDelta)

        ScreenUtils.clear(game.colors { map.clear })
        worldViewport.apply()
        useProjection(worldCamera.combined)
        groundView.render(context)
        wallView.render(context)
        sceneView.render(context)
        signView.render(context)

        uiViewport.apply()
        uiViewport.camera.update()
        useProjection(uiViewport.camera.combined)
        labelView.render(context)
        controlsView.render(context)
        cardView.render(context)
        confirmationView.render(context)
        frameLookup.endFrame()
        captureRuntime.captureFrameIfRecording()
        captureRuntime.overlay?.render(
            game.renderContext.spriteBatch,
            game.renderContext.uiFont,
            camera.currentShot(),
            game.colors { capture.statusText }
        )
    }

    private fun glideTo(levelId: String, seconds: Float) {
        val bounds = layout.building(levelId)?.bounds ?: return
        camera.glideTo(CameraShot(bounds.centerX(), bounds.centerY(), camera.targetZoom, seconds))
    }

    private fun press(control: MapControl) {
        when (control) {
            MapControl.LANGUAGE -> LocaleManager.cycleLocale()
            MapControl.HINTS -> hintsEnabled = tutorialSettings.toggleHints()
            MapControl.REPLAY_TUTORIAL -> {
                tutorialSettings.replayTutorial(levels)
                replayedMessageSeconds = MESSAGE_SECONDS
            }
        }
    }

    private fun updateViewports(width: Int, height: Int) {
        uiViewport.update(width, height, true)
        // Not re-centred: the camera rig owns the world camera's position.
        worldViewport.update(width, height, false)
        applyCameraPose()
    }

    private fun applyCameraPose() {
        worldCamera.position.set(camera.renderCenterX(), camera.renderCenterY(), 0f)
        worldCamera.zoom = 1f / camera.zoom
        worldCamera.update()
    }

    private fun useProjection(projection: Matrix4) {
        game.renderContext.shapeRenderer.projectionMatrix = projection
        game.renderContext.spriteBatch.projectionMatrix = projection
    }

    private companion object {
        const val LOG_TAG = "FactoryMapScreen"
        const val MESSAGE_SECONDS = 2.5f
        const val MAX_FRAME_DELTA_SECONDS = 0.1f
    }
}
