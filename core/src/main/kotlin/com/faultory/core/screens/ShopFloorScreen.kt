package com.faultory.core.screens

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputMultiplexer
import com.badlogic.gdx.InputProcessor
import com.badlogic.gdx.ScreenAdapter
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.ScreenUtils
import com.badlogic.gdx.utils.viewport.FitViewport
import com.faultory.core.FaultoryGame
import com.faultory.core.capture.CaptureRuntime
import com.faultory.core.config.GameConfig
import com.faultory.core.config.UiMetrics
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.PurchaseOffer
import com.faultory.core.content.ShopCatalog
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.ShiftStartedEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.graphics.ProductOrientationMemory
import com.faultory.core.graphics.SkinFrameLookup
import com.faultory.core.save.GameSave
import com.faultory.core.scenery.SceneryLayout
import com.faultory.core.scenery.WallRing
import com.faultory.core.screens.menu.GameMenu
import com.faultory.core.screens.menu.MenuInput
import com.faultory.core.screens.menu.MenuLayer
import com.faultory.core.screens.shopfloor.AssignmentCommands
import com.faultory.core.screens.shopfloor.AssignmentGlow
import com.faultory.core.screens.shopfloor.AssignmentGlowRenderer
import com.faultory.core.screens.shopfloor.BankPanel
import com.faultory.core.screens.shopfloor.BankPanelRenderer
import com.faultory.core.screens.shopfloor.BeltSpriteRenderer
import com.faultory.core.screens.shopfloor.BreakageRenderer
import com.faultory.core.screens.shopfloor.CaptureDebugLayer
import com.faultory.core.screens.shopfloor.CatalogLookup
import com.faultory.core.screens.shopfloor.CostumeRenderer
import com.faultory.core.screens.shopfloor.CompletionModalRenderer
import com.faultory.core.screens.shopfloor.DoorLightRenderer
import com.faultory.core.screens.shopfloor.DoorRenderer
import com.faultory.core.screens.shopfloor.EntitySpriteLayer
import com.faultory.core.screens.shopfloor.FailureBlinkController
import com.faultory.core.screens.shopfloor.GridBackgroundRenderer
import com.faultory.core.screens.shopfloor.HintOverlay
import com.faultory.core.screens.shopfloor.HintRenderer
import com.faultory.core.screens.shopfloor.HoverState
import com.faultory.core.screens.shopfloor.HudRenderer
import com.faultory.core.screens.shopfloor.ItemCardContent
import com.faultory.core.screens.shopfloor.ItemCardOverlay
import com.faultory.core.screens.shopfloor.ItemCardRenderer
import com.faultory.core.screens.shopfloor.MachineDragController
import com.faultory.core.screens.shopfloor.ObjectContextMenuRenderer
import com.faultory.core.screens.shopfloor.PlacedObjectRenderer
import com.faultory.core.screens.shopfloor.PlacementController
import com.faultory.core.screens.shopfloor.PlacementPreviewRenderer
import com.faultory.core.screens.shopfloor.FloorEar
import com.faultory.core.screens.shopfloor.FloorEffects
import com.faultory.core.screens.shopfloor.FloorEffectsRenderer
import com.faultory.core.screens.shopfloor.FloorEventPlaces
import com.faultory.core.screens.shopfloor.HudGauges
import com.faultory.core.screens.shopfloor.HudMotion
import com.faultory.core.screens.shopfloor.ResultsReveal
import com.faultory.core.screens.shopfloor.SHOP_PLAY_WINDOW
import com.faultory.core.screens.shopfloor.ShopFloorSounds
import com.faultory.core.screens.shopfloor.ShiftFrameDriver
import com.faultory.core.screens.shopfloor.ShiftLifecycleController
import com.faultory.core.screens.shopfloor.ShopCameraGate
import com.faultory.core.screens.shopfloor.ShopFloorControllers
import com.faultory.core.screens.shopfloor.ShopFloorFrameFactory
import com.faultory.core.screens.shopfloor.ShopFloorGeometry
import com.faultory.core.screens.shopfloor.ShopFloorInput
import com.faultory.core.screens.shopfloor.ShopFloorRenderContext
import com.faultory.core.screens.shopfloor.ShopFloorView
import com.faultory.core.screens.shopfloor.UpdateCounterRenderer
import com.faultory.core.screens.shopfloor.UpgradeFlowController
import com.faultory.core.screens.shopfloor.TipsyMarkRenderer
import com.faultory.core.screens.shopfloor.UpgradeModalRenderer
import com.faultory.core.screens.shopfloor.WaveNotices
import com.faultory.core.screens.shopfloor.WaveNoticesRenderer
import com.faultory.core.screens.shopfloor.WorkerAssignmentController
import com.faultory.core.screens.shopfloor.WorkerDragController
import com.faultory.core.screens.worldview.CameraBounds
import com.faultory.core.screens.worldview.CameraInput
import com.faultory.core.screens.worldview.CameraRig
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.GatedLayer
import com.faultory.core.screens.worldview.PanKeys
import com.faultory.core.screens.worldview.PointerState
import com.faultory.core.screens.worldview.TerrainRenderer
import com.faultory.core.screens.worldview.WallRenderer
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.tutorial.HintEngine
import com.faultory.core.tutorial.HintUiState
import com.faultory.core.tutorial.HintWorld

class ShopFloorScreen(
    private val game: FaultoryGame,
    private val level: LevelDefinition,
    private val nextLevel: LevelDefinition?,
    private val shopFloor: ShopFloor,
    saveSnapshot: GameSave,
    private val shopCatalog: ShopCatalog,
    private val captureRuntime: CaptureRuntime = CaptureRuntime.forLevel(level.id)
) : ScreenAdapter() {
    // Two viewports over the same window: chrome stays fixed in virtual-screen units while the
    // world camera pans and zooms underneath it. Both letterbox identically.
    private val uiViewport = FitViewport(GameConfig.virtualWidth, GameConfig.virtualHeight)
    private val worldCamera = OrthographicCamera()
    private val worldViewport = FitViewport(GameConfig.virtualWidth, GameConfig.virtualHeight, worldCamera)
    private val camera = CameraRig(CameraBounds.of(shopFloor.blueprint.camera, SHOP_PLAY_WINDOW))
    private val pointerState = PointerState(uiViewport, worldViewport, camera.bounds)
    private val catalogLookup = CatalogLookup(shopCatalog)
    private val events = ShopFloorEvents(game.eventBus) { level.id }
    private val shiftLifecycle = ShiftLifecycleController(
        host = game,
        level = level,
        nextLevel = nextLevel,
        shopFloor = shopFloor,
        workerProfilesById = catalogLookup.workerProfilesById,
        initialSave = saveSnapshot,
        events = events,
        stepSeconds = captureRuntime.fixedDeltaSeconds ?: GameConfig.simulationStepSeconds
    )
    private val bankPanel = BankPanel(catalogLookup)
    private val failureBlink = FailureBlinkController()
    private val shiftFrame = ShiftFrameDriver(shiftLifecycle, failureBlink)
    private val hoverState = HoverState()
    private val geometry = ShopFloorGeometry(shopFloor)
    private val effects = FloorEffects(game.effectCatalog(), FloorEventPlaces(shopFloor, geometry)::placeOf)
    private val frameFactory = ShopFloorFrameFactory(shopFloor, geometry, effects::liftOf)
    private val hudMotion = HudMotion(
        motion = game.colors.theme.motion,
        startCash = shopFloor.cash,
        startStars = shiftLifecycle.dayDirector.earnedStars,
        onSound = game.audio::play
    )

    /** Set when the shift ends. */
    private var resultsReveal: ResultsReveal? = null
    private val atlasProvider: (String) -> TextureAtlas? = game.skinRegistry::atlas
    private val frameLookup = SkinFrameLookup(atlasProvider)
    private val productOrientations = ProductOrientationMemory()
    private val renderContext = ShopFloorRenderContext(
        shapeRenderer = game.renderContext.shapeRenderer,
        spriteBatch = game.renderContext.spriteBatch,
        font = game.renderContext.uiFont,
        largeFont = game.renderContext.largeFont,
        colors = game.colors,
        frameLookup = frameLookup,
        skinRegistry = game.skinRegistry,
        productOrientations = productOrientations,
        art = game.interfaceArt()
    )
    private val machineDrag = MachineDragController(
        shopFloor = shopFloor,
        failureBlink = failureBlink,
        shiftLifecycle = shiftLifecycle
    )
    private val upgradeFlow = UpgradeFlowController(
        shopFloor = shopFloor,
        catalogLookup = catalogLookup,
        shiftLifecycle = shiftLifecycle
    )
    private val assignments = AssignmentCommands(shopFloor, catalogLookup, failureBlink, shiftLifecycle)
    private val workerDrag = WorkerDragController(shopFloor, assignments)
    private val workerAssignment = WorkerAssignmentController(
        shopFloor = shopFloor,
        catalogLookup = catalogLookup,
        bankPanel = bankPanel,
        assignments = assignments,
        shiftLifecycle = shiftLifecycle,
        upgradeFlow = upgradeFlow
    )
    private val assignmentGlow = AssignmentGlow(shopFloor, catalogLookup, workerDrag, workerAssignment)
    private val placement = PlacementController(
        shopFloor = shopFloor,
        catalogLookup = catalogLookup,
        bankPanel = bankPanel,
        shiftLifecycle = shiftLifecycle
    )
    private val spriteDrawnIds = mutableSetOf<String>()
    private val spriteDrawnProductIds = mutableSetOf<String>()
    private val spriteDrawnBeltTiles = mutableSetOf<TileCoordinate>()
    private val chromeVisibility = captureRuntime.chromeVisibility
    private val waveNotices = WaveNotices(
        waves = level.waves,
        visitorCatalog = game.visitorCatalog(),
        shopFloor = shopFloor,
        shiftLifecycle = shiftLifecycle,
        visibility = chromeVisibility,
        textHeight = ::wrappedTextHeight
    )
    private val sceneryContent = game.sceneryContent()
    private val sceneryLayout = SceneryLayout.build(
        spec = shopFloor.blueprint.scenery,
        floor = shopFloor.grid.floor,
        openings = WallRing.openingsThrough(shopFloor.grid.floor, shopFloor.grid.orderedBeltPaths),
        content = sceneryContent,
        extent = camera.bounds.sceneryExtent(camera.zoomLadder)
    )

    // Scenery draws first, in views of its own: a ShopFloorView runs each pass across all of its
    // layers, so ground art inside the world view would paint over the world's fill-pass shapes
    // (belt fallbacks, wet tiles), and the ground's sprites would likewise bury the walls' fill.
    private val groundView = ShopFloorView(listOf(TerrainRenderer(sceneryLayout, sceneryContent.tiles.tiles)))
    private val wallView = ShopFloorView(listOf(
        WallRenderer(sceneryLayout, sceneryContent.walls.walls, game.colors { scenery.wall })
    ))

    private val entityLayer =
        EntitySpriteLayer(shopFloor, catalogLookup, geometry, spriteDrawnIds, spriteDrawnProductIds)
    private val sounds = ShopFloorSounds(
        catalog = game.audio.catalog,
        player = game.audio.player,
        placeOf = FloorEar(camera)::placeOf,
        shopFloor = shopFloor,
        geometry = geometry,
        cyclesOf = entityLayer::cyclesOf
    )

    // World layers draw through the movable world camera; chrome layers draw afterwards, fixed in
    // virtual-screen units, so the world never paints over the interface however it is framed.
    private val worldView = ShopFloorView(
        listOf(
            GridBackgroundRenderer(shopFloor, spriteDrawnBeltTiles, chromeVisibility),
            BeltSpriteRenderer(shopFloor, spriteDrawnBeltTiles),
            DoorRenderer(shopFloor),
            DoorLightRenderer(shopFloor, waveNotices),
            GatedLayer(
                PlacementPreviewRenderer(shopFloor, geometry, placement, hoverState),
                ChromeElement.PLACEMENT_PREVIEW,
                chromeVisibility
            ),
            entityLayer,
            GatedLayer(
                AssignmentGlowRenderer(shopFloor, assignmentGlow),
                ChromeElement.ASSIGNMENT_GLOW,
                chromeVisibility
            ),
            PlacedObjectRenderer(
                shopFloor,
                catalogLookup,
                geometry,
                workerAssignment,
                failureBlink,
                hoverState,
                spriteDrawnIds,
                spriteDrawnProductIds,
                chromeVisibility
            ),
            GatedLayer(CaptureDebugLayer(shopFloor), ChromeElement.DEBUG_OVERLAY, chromeVisibility)
        )
    )
    // Over the whole floor, so that a sprite hides no costume, no puff, no bubble, no crack and no counter.
    private val effectsView = ShopFloorView(
        listOf(
            BreakageRenderer(shopFloor, chromeVisibility),
            CostumeRenderer(),
            TipsyMarkRenderer(shopFloor),
            GatedLayer(UpdateCounterRenderer(shopFloor), ChromeElement.UPDATE_COUNTERS, chromeVisibility),
            FloorEffectsRenderer(effects, game.artSource, chromeVisibility)
        )
    )
    private val chromeView = ShopFloorView(
        listOf(
            GatedLayer(
                HudRenderer(shopFloor, catalogLookup, bankPanel, workerAssignment, shiftLifecycle, hoverState),
                ChromeElement.HUD_BAND,
                chromeVisibility
            ),
            GatedLayer(HudGauges(level, shiftLifecycle, hudMotion), ChromeElement.HUD_BAND, chromeVisibility),
            GatedLayer(
                BankPanelRenderer(bankPanel, shopFloor, catalogLookup, chromeVisibility),
                ChromeElement.BANK_PANEL,
                chromeVisibility
            ),
            WaveNoticesRenderer(waveNotices)
        )
    )

    /** On the game's bus, as the simulation publishes through a [ShopFloorEvents] of its own. */
    private val hearEvent: (GameEvent) -> Unit = { event ->
        sounds.heard(event)
        effects.happened(event)
    }

    /** Lives from [show] to [hide], as it listens to the game's event bus. */
    private var hintEngine: HintEngine? = null
    private val hintOverlay = HintOverlay(
        shopFloor = shopFloor,
        bankPanel = bankPanel,
        camera = camera,
        visibility = chromeVisibility,
        textWidth = { text -> renderContext.hintLayout.apply { setText(game.renderContext.uiFont, text) }.width },
        onClose = { hintId -> hintEngine?.silence(hintId) }
    )

    /** Set in [show], with the unlocks as they stand at level open. */
    private var itemCardContent: ItemCardContent? = null
    private val itemCard = ItemCardOverlay(
        bankPanel = bankPanel,
        visibility = chromeVisibility,
        linesFor = { offer -> requireNotNull(itemCardContent).linesFor(offer) },
        textHeight = ::wrappedTextHeight
    )

    // Views of their own for the same reason as the scenery: a view draws all fills before any
    // text, so in one view the bank's labels would print over a hint, and a hint over a menu.
    private val hintView = ShopFloorView(
        listOf(GatedLayer(HintRenderer(hintOverlay), ChromeElement.HINTS, chromeVisibility))
    )
    private val popupView = ShopFloorView(
        listOf(
            GatedLayer(ObjectContextMenuRenderer(workerAssignment), ChromeElement.CONTEXT_MENU, chromeVisibility),
            GatedLayer(UpgradeModalRenderer(upgradeFlow, shopFloor), ChromeElement.MODALS, chromeVisibility),
            GatedLayer(
                CompletionModalRenderer(level, shiftLifecycle, hoverState) { resultsReveal },
                ChromeElement.MODALS,
                chromeVisibility
            )
        )
    )
    // Last, so a card covers whatever a menu left under it.
    private val itemCardView = ShopFloorView(
        listOf(GatedLayer(ItemCardRenderer(itemCard), ChromeElement.ITEM_CARD, chromeVisibility))
    )
    private val menu = GameMenu(
        visibility = chromeVisibility,
        textHeight = ::wrappedTextHeight,
        keys = game.settings.keys,
        onOpened = ::holdInteraction,
        onClosed = { input.refreshPointer() },
        onSound = game.audio::play
    )
    private val menuPages = game.menuPages(menu, onTutorialChanged = {
        hintEngine?.settingsChanged(game.preferencesRepository.load().hintsEnabled)
    })
    private val menuView = ShopFloorView(
        listOf(GatedLayer(MenuLayer(menu), ChromeElement.GAME_MENU, chromeVisibility))
    )
    private val input: ShopFloorInput = ShopFloorInput(
        shopFloor = shopFloor,
        pointerState = pointerState,
        hoverState = hoverState,
        bankPanel = bankPanel,
        controllers = ShopFloorControllers(
            placement = placement,
            workerAssignment = workerAssignment,
            machineDrag = machineDrag,
            workerDrag = workerDrag,
            upgradeFlow = upgradeFlow,
            itemCard = itemCard,
            hints = hintOverlay,
            keys = game.settings.keys,
            openMenu = { if (!openPauseMenu()) shiftLifecycle.returnToFactoryMap() }
        ),
        shiftLifecycle = shiftLifecycle
    )
    private val cameraInput: CameraInput = CameraInput(
        camera = camera,
        pointerState = pointerState,
        gate = ShopCameraGate(bankPanel, workerAssignment, shiftLifecycle, upgradeFlow),
        panKeys = { PanKeys.withArrows(game.settings.keys) }
    )

    private val hintUiState = object : HintUiState {
        override val selectedCard: PurchaseOffer? get() = bankPanel.selectedKey
        override val draggedWorkerId: String? get() = workerDrag.draggedWorkerId
        override val pendingAssignmentWorkerId: String? get() = workerAssignment.assignmentPendingWorkerId
        override val menuObjectId: String? get() = workerAssignment.contextMenu?.objectId
        override val isPaused: Boolean get() = shiftLifecycle.isPaused
        override val isModalOpen: Boolean
            get() = upgradeFlow.isModalOpen || shiftLifecycle.isShiftEnded || itemCard.offer != null ||
                menu.isOpen
        override val isQualityBelowThreshold: Boolean get() = !shiftLifecycle.dayDirector.meetsQuality
    }

    // Capture mode's hotkeys, when present, sit ahead of the game's own input so they always work.
    // The camera sits last: it only receives what the game declined, so a press that means
    // something never turns into a pan.
    private val activeInputProcessor: InputProcessor = InputMultiplexer().apply {
        captureRuntime.input?.let { captureInput -> addProcessor(captureInput) }
        addProcessor(MenuInput(menu, pointerState, game.settings.keys, game.settings.window::toggleFullscreen))
        addProcessor(input)
        addProcessor(cameraInput)
    }
    private var lastAppliedRecordingState = false

    // Refilled at the end of every render to prune the orientation memory; a fresh set per frame is
    // one allocation per frame for a set that never leaves this method.
    private val liveProductIds: MutableSet<String> = mutableSetOf()

    override fun show() {
        updateViewports(Gdx.graphics.width, Gdx.graphics.height)
        // The live view, deliberately: both of these outlive this call — the context is held by
        // upgradeFlow and the placed-object list by the encounter engine, for the whole shift — and
        // "is this machine placed" should mean now, not at the moment the shift started. Neither
        // outlives the screen; FaultoryGame clears the engine's list when the level closes.
        val placedObjects = shopFloor.placedObjects
        val ctx = game.buildEvaluationContext(
            levelId = level.id,
            placedObjects = placedObjects
        )
        bankPanel.rebuild(level, ctx)
        bankPanel.layout()
        bankPanel.usedUnitIds = game.tutorialProgressRepository.load().usedUnitIds
        itemCardContent = ItemCardContent(catalogLookup, level, ctx)
        game.updateEncounterPlacedObjects(placedObjects)
        upgradeFlow.evaluationContext = ctx
        hintEngine = HintEngine(
            catalog = game.hintCatalog(),
            world = HintWorld(level.id, shopFloor, shopCatalog, bankPanel.entries.map { it.key }, ctx),
            ui = hintUiState,
            progressRepository = game.tutorialProgressRepository,
            eventBus = game.eventBus,
            isEnabled = game.preferencesRepository.load().hintsEnabled
        )
        if (shiftLifecycle.finalizeIfNeeded()) {
            onShiftEnded()
        }
        Gdx.input.inputProcessor = activeInputProcessor
        game.eventBus.subscribe(hearEvent)
        events.publish { ShiftStartedEvent(levelId = it) }
    }

    override fun hide() {
        game.eventBus.unsubscribe(hearEvent)
        shiftLifecycle.leave()
        hintEngine?.detach()
        hintEngine = null
        cameraInput.clear()
        if (Gdx.input.inputProcessor === activeInputProcessor) {
            Gdx.input.inputProcessor = null
        }
    }

    override fun pause() {
        shiftLifecycle.persistIfNeededOnHide()
        if (game.settings.window.pausesOnFocusLoss && !shiftLifecycle.isShiftEnded && !menu.isOpen) {
            openPauseMenu()
        }
    }

    override fun render(delta: Float) {
        // Capture mode substitutes a fixed timestep so a take is frame-exact and repeatable, and so
        // exported frames are a true fixed-rate video regardless of how slowly PNG writes run.
        // Outside capture, a raw delta is clamped: a hitch (GC pause, alt-tab, a breakpoint) must
        // not advance the simulation by seconds in one step - it slows down instead of jumping.
        val effectiveDelta = captureRuntime.fixedDeltaSeconds ?: delta.coerceAtMost(MAX_FRAME_DELTA_SECONDS)
        // An open menu holds everything on the floor still, a script's clock included.
        val floorDelta = if (menu.isOpen) 0f else effectiveDelta
        captureRuntime.tick(floorDelta)
        captureRuntime.session.takeCameraCue()?.let(camera::glideTo)
        if (captureRuntime.isActive) {
            applyRecordingFramePacing()
        }

        shiftFrame.advance(floorDelta, ::onShiftEnded)
        // Before the frame is captured, which holds the lifts.
        effects.update(floorDelta)
        hudMotion.update(shopFloor.cash, shiftLifecycle.dayDirector.earnedStars, floorDelta)
        resultsReveal?.update(floorDelta)
        assignmentGlow.update(floorDelta)
        itemCard.update(floorDelta)
        hintEngine?.update(floorDelta)

        // The effective delta, never the raw one: under capture mode a camera move is part of the
        // take and has to replay frame-exactly like the simulation does.
        camera.update(effectiveDelta)
        applyCameraPose()
        // After the camera, so a hint follows its target in the same frame.
        hintOverlay.update(hintEngine?.activeHint?.takeUnless { hintUiState.isModalOpen }, effectiveDelta)
        camera.writeVisibleWorld(renderContext.visibleWorld)
        if (camera.moved) {
            input.refreshPointer()
        }

        ScreenUtils.clear(game.colors { floor.clear })
        renderContext.delta = floorDelta
        renderContext.art.update(effectiveDelta)
        geometry.walkers.advance(floorDelta)
        renderContext.frame = frameFactory.capture()

        worldViewport.apply()
        useProjection(worldCamera.combined)
        groundView.render(renderContext)
        wallView.render(renderContext)
        worldView.render(renderContext)
        effectsView.render(renderContext)
        soundFloor(floorDelta)

        uiViewport.apply()
        uiViewport.camera.update()
        useProjection(uiViewport.camera.combined)
        chromeView.render(renderContext)
        hintView.render(renderContext)
        popupView.render(renderContext)
        itemCardView.render(renderContext)
        menuView.render(renderContext)

        // Frame export reads the back buffer here, before any operator-only overlay draws, so the
        // exported PNG never contains capture mode's own status text.
        captureRuntime.captureFrameIfRecording()
        captureRuntime.overlay?.render(
            game.renderContext.spriteBatch,
            game.renderContext.uiFont,
            camera.currentShot(),
            game.colors { capture.statusText }
        )
        frameLookup.endFrame()
        liveProductIds.clear()
        shopFloor.activeProducts.mapTo(liveProductIds) { it.id }
        productOrientations.retain(liveProductIds)
    }

    override fun resize(width: Int, height: Int) {
        updateViewports(width, height)
        bankPanel.layout()
    }

    override fun dispose() {
        if (Gdx.input.inputProcessor === activeInputProcessor) {
            Gdx.input.inputProcessor = null
        }
    }

    /** Follows the drawing, so that a step sounds in the frame that shows it. */
    private fun soundFloor(floorDelta: Float) {
        val isRunning = !menu.isOpen && !shiftLifecycle.isPaused && !shiftLifecycle.isShiftEnded
        sounds.update(renderContext.frame, floorDelta, isRunning)
        if (!isRunning) game.audio.duck()
    }

    /** False when capture mode hides menus. */
    private fun openPauseMenu(): Boolean =
        menu.open(menuPages.pause(shiftLifecycle::replayLevel, shiftLifecycle::returnToFactoryMap))

    private fun holdInteraction() {
        input.cancelDrags()
        cameraInput.clear()
    }

    private fun wrappedTextHeight(text: String, width: Float): Float = renderContext.hintLayout
        .apply { setText(game.renderContext.uiFont, text, Color.WHITE, width, Align.left, true) }
        .height

    private fun onShiftEnded() {
        shiftLifecycle.currentSave.lastCompletedRun?.let { run ->
            resultsReveal = ResultsReveal(run, game.colors.theme.motion, game.audio::play)
                .also { if (!shiftLifecycle.hasNewResults) it.finish() }
        }
        input.clearInteractionStateForShiftEnd()
        cameraInput.clear()
    }

    private fun updateViewports(width: Int, height: Int) {
        uiViewport.update(width, height, true)
        // Not re-centred: the camera rig owns the world camera's position, re-applied right after.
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

    /**
     * A synchronous PNG write costs tens of milliseconds, so exporting needs the frame pacing that
     * would otherwise fight it (vsync, the FPS cap) dropped for as long as it runs - reacting here,
     * to the live [com.faultory.core.capture.CaptureSession.isRecording], rather than only at
     * launch, is what makes `F10` and an authored `record` cue take effect immediately instead of
     * only `-Dfaultory.capture.export=true`.
     */
    private fun applyRecordingFramePacing() {
        val recording = captureRuntime.session.isRecording
        if (recording == lastAppliedRecordingState) return
        lastAppliedRecordingState = recording
        if (recording) {
            Gdx.graphics.setVSync(false)
            Gdx.graphics.setForegroundFPS(0)
        } else {
            Gdx.graphics.setVSync(true)
            Gdx.graphics.setForegroundFPS(UiMetrics.targetFps)
        }
    }

    private companion object {
        /** Largest real-time step the simulation will take in one frame - a ~10 fps floor. */
        const val MAX_FRAME_DELTA_SECONDS = 0.1f
    }
}
