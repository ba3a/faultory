package com.faultory.core

import com.badlogic.gdx.Game
import com.badlogic.gdx.utils.GdxRuntimeException
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Screen
import com.badlogic.gdx.assets.AssetManager
import com.badlogic.gdx.assets.loaders.resolvers.InternalFileHandleResolver
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator
import com.faultory.core.assets.AssetPaths
import com.faultory.core.audio.GameAudio
import com.faultory.core.audio.GdxSoundOutput
import com.faultory.core.audio.SoundCatalog
import com.faultory.core.audio.SoundCatalogAssetLoader
import com.faultory.core.assets.RequiredAssetFailure
import com.faultory.core.capture.defaultPreferencesFor
import com.faultory.core.capture.persistenceRootFor
import com.faultory.core.config.CaptureMode
import com.faultory.core.controls.KeyBindings
import com.faultory.core.content.LevelCatalog
import com.faultory.core.content.LevelCatalogAssetLoader
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.SceneryStyleCatalog
import com.faultory.core.content.SceneryStyleCatalogAssetLoader
import com.faultory.core.content.ShopCatalog
import com.faultory.core.content.ShopCatalogAssetLoader
import com.faultory.core.content.TerrainCatalog
import com.faultory.core.content.TerrainCatalogAssetLoader
import com.faultory.core.content.TileCatalog
import com.faultory.core.content.TileCatalogAssetLoader
import com.faultory.core.content.VisitorCatalog
import com.faultory.core.content.VisitorCatalogAssetLoader
import com.faultory.core.content.WallCatalog
import com.faultory.core.content.WallCatalogAssetLoader
import com.faultory.core.effects.EffectCatalog
import com.faultory.core.effects.EffectCatalogAssetLoader
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.ConditionLibraryAssetLoader
import com.faultory.core.encounters.EncounterCatalog
import com.faultory.core.encounters.EncounterCatalogAssetLoader
import com.faultory.core.encounters.EncounterEngine
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.encounters.EventBus
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.FactoryMapAssetLoader
import com.faultory.core.graphics.ArtSource
import com.faultory.core.graphics.SkinArtSource
import com.faultory.core.graphics.SkinDefinition
import com.faultory.core.graphics.InteractionCatalog
import com.faultory.core.graphics.InteractionCatalogAssetLoader
import com.faultory.core.graphics.SkinDefinitionAssetLoader
import com.faultory.core.graphics.SkinReferences
import com.faultory.core.graphics.SkinRegistry
import com.faultory.core.i18n.CatalogTranslations
import com.faultory.core.i18n.InterfaceTexts
import com.faultory.core.i18n.LocaleManager
import com.faultory.core.i18n.SupportedLocale
import com.faultory.core.i18n.gameTexts
import com.faultory.core.render.BlendedShapeRenderer
import com.faultory.core.render.RenderContext
import com.faultory.core.save.EncounterProgressRepository
import com.faultory.core.save.GameSave
import com.faultory.core.save.LocalEncounterProgressRepository
import com.faultory.core.save.LocalMapProgressRepository
import com.faultory.core.save.MapProgressRepository
import com.faultory.core.save.LocalPlayerPreferencesRepository
import com.faultory.core.save.LocalSaveRepository
import com.faultory.core.save.LocalTutorialProgressRepository
import com.faultory.core.save.PlayerPreferencesRepository
import com.faultory.core.save.rememberLocale
import com.faultory.core.save.ProgressReset
import com.faultory.core.save.SaveRepository
import com.faultory.core.save.TutorialProgressRepository
import com.faultory.core.scenery.SceneryContent
import com.faultory.core.screens.BootScreen
import com.faultory.core.screens.FactoryMapScreen
import com.faultory.core.screens.ScreenChange
import com.faultory.core.render.drawCurtain
import com.faultory.core.screens.menu.GameMenu
import com.faultory.core.screens.menu.MenuPages
import com.faultory.core.screens.worldview.InterfaceArt
import com.faultory.core.screens.shopfloor.ShiftLifecycleHost
import com.faultory.core.settings.GdxGameWindow
import com.faultory.core.settings.PlayerSettings
import com.faultory.core.settings.SoundSettings
import com.faultory.core.settings.WindowSettings
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopBlueprintAssetLoader
import com.faultory.core.theme.ThemeColors
import com.faultory.core.theme.UiTheme
import com.faultory.core.theme.fontCharacters
import com.faultory.core.theme.interfaceFontParameter
import com.faultory.core.theme.readUiTheme
import com.faultory.core.tutorial.HintCatalog
import com.faultory.core.tutorial.HintCatalogAssetLoader
import com.faultory.core.tutorial.TutorialSettings
import kotlin.random.Random
import kotlin.text.Charsets

class FaultoryGame(
    /** What the player's keyboard prints on a key, or null when it has no say. */
    private val keyboardLabel: (keycode: Int) -> String? = { null }
) : Game(), ShiftLifecycleHost {
    lateinit var renderContext: RenderContext
        private set

    override lateinit var saveRepository: SaveRepository
        private set

    override lateinit var tutorialProgressRepository: TutorialProgressRepository
        private set

    lateinit var assetManager: AssetManager
        private set

    lateinit var skinRegistry: SkinRegistry
        private set

    lateinit var preferencesRepository: PlayerPreferencesRepository
        private set

    lateinit var mapProgressRepository: MapProgressRepository
        private set

    lateinit var settings: PlayerSettings
        private set

    private val audioWhenBooted = lazy {
        val catalog = loadedOrNull(AssetPaths.soundCatalog, SoundCatalog::class.java) ?: SoundCatalog()
        GameAudio(catalog, GdxSoundOutput(catalog), settings.sound)
    }

    /** Opened by the first screen after boot, once the sound catalog is resident. */
    val audio: GameAudio by audioWhenBooted

    /** Art of the interface and of effects, shared so that a missing skin is reported once. */
    val artSource: ArtSource by lazy {
        SkinArtSource(skinRegistry::get, skinRegistry::atlas) { skinId ->
            Gdx.app.error("FaultoryGame", "Art '$skinId' is missing; the shape is drawn instead.")
        }
    }

    /** The interface theme, read before the first draw. */
    lateinit var colors: ThemeColors
        private set

    val eventBus: EventBus = EventBus()

    private val screenChange by lazy { ScreenChange(colors.theme.motion) }

    /** Without the map no level can be reached, so boot stops on this. */
    val factoryMapFailure = RequiredAssetFailure(AssetPaths.factoryMap)

    private lateinit var encounterProgressRepository: EncounterProgressRepository
    private var encounterEngine: EncounterEngine? = null

    override fun create() {
        SupportedLocale.load(::readAsset)
        val interfaceTexts = InterfaceTexts(::readAsset)
        colors = ThemeColors(readUiTheme(::readAsset))
        val texts = gameTexts(::readAsset, interfaceTexts)
        renderContext = RenderContext(
            spriteBatch = SpriteBatch(),
            uiFont = createUiFont(colors.theme.font.size, texts),
            largeFont = createUiFont(colors.theme.font.largeSize, texts),
            shapeRenderer = BlendedShapeRenderer()
        )
        val persistenceRoot = persistenceRoot()
        saveRepository = LocalSaveRepository(rootDirectory = persistenceRoot)
        encounterProgressRepository = LocalEncounterProgressRepository(rootDirectory = persistenceRoot)
        preferencesRepository = LocalPlayerPreferencesRepository(
            rootDirectory = persistenceRoot,
            defaults = defaultPreferencesFor(CaptureMode.settings)
        )
        tutorialProgressRepository = LocalTutorialProgressRepository(rootDirectory = persistenceRoot)
        mapProgressRepository = LocalMapProgressRepository(rootDirectory = persistenceRoot)
        readPreferences(interfaceTexts)

        val fileHandleResolver = InternalFileHandleResolver()
        assetManager = AssetManager(fileHandleResolver).apply {
            setErrorListener(factoryMapFailure)
            setLoader(ShopCatalog::class.java, ShopCatalogAssetLoader(fileHandleResolver))
            setLoader(LevelCatalog::class.java, LevelCatalogAssetLoader(fileHandleResolver))
            setLoader(ShopBlueprint::class.java, ShopBlueprintAssetLoader(fileHandleResolver))
            setLoader(SkinDefinition::class.java, SkinDefinitionAssetLoader(fileHandleResolver))
            setLoader(ConditionLibrary::class.java, ConditionLibraryAssetLoader(fileHandleResolver))
            setLoader(EncounterCatalog::class.java, EncounterCatalogAssetLoader(fileHandleResolver))
            setLoader(InteractionCatalog::class.java, InteractionCatalogAssetLoader(fileHandleResolver))
            setLoader(VisitorCatalog::class.java, VisitorCatalogAssetLoader(fileHandleResolver))
            setLoader(TerrainCatalog::class.java, TerrainCatalogAssetLoader(fileHandleResolver))
            setLoader(TileCatalog::class.java, TileCatalogAssetLoader(fileHandleResolver))
            setLoader(WallCatalog::class.java, WallCatalogAssetLoader(fileHandleResolver))
            setLoader(SceneryStyleCatalog::class.java, SceneryStyleCatalogAssetLoader(fileHandleResolver))
            setLoader(HintCatalog::class.java, HintCatalogAssetLoader(fileHandleResolver))
            setLoader(SoundCatalog::class.java, SoundCatalogAssetLoader(fileHandleResolver))
            setLoader(EffectCatalog::class.java, EffectCatalogAssetLoader(fileHandleResolver))
            setLoader(FactoryMap::class.java, FactoryMapAssetLoader(fileHandleResolver))
            loadCatalogs()
            finishLoadingAsset<ShopCatalog>(AssetPaths.shopCatalog)
            enqueueSkinDefinitions(fileHandleResolver)
        }
        skinRegistry = SkinRegistry(assetManager)

        setScreen(BootScreen(this))
    }

    private fun AssetManager.loadCatalogs() {
        load(AssetPaths.levelCatalog, LevelCatalog::class.java)
        load(AssetPaths.shopCatalog, ShopCatalog::class.java)
        load(AssetPaths.conditionLibrary, ConditionLibrary::class.java)
        load(AssetPaths.encounterCatalog, EncounterCatalog::class.java)
        load(AssetPaths.interactionCatalog, InteractionCatalog::class.java)
        load(AssetPaths.visitorCatalog, VisitorCatalog::class.java)
        load(AssetPaths.terrainCatalog, TerrainCatalog::class.java)
        load(AssetPaths.tileCatalog, TileCatalog::class.java)
        load(AssetPaths.wallCatalog, WallCatalog::class.java)
        load(AssetPaths.sceneryStyleCatalog, SceneryStyleCatalog::class.java)
        load(AssetPaths.hintCatalog, HintCatalog::class.java)
        load(AssetPaths.soundCatalog, SoundCatalog::class.java)
        load(AssetPaths.effectCatalog, EffectCatalog::class.java)
        load(AssetPaths.factoryMap, FactoryMap::class.java)
    }

    /**
     * Opens [next] behind the curtain. It is built only then, while nothing moves on screen.
     * Footage is cut elsewhere, so a capture run changes at once.
     */
    fun changeScreen(next: () -> Screen) {
        if (CaptureMode.settings.isActive) {
            setScreen(next())
            return
        }
        Gdx.input.inputProcessor = null
        screenChange.request { setScreen(next()) }
    }

    override fun render() {
        // The screen that goes stands still: its shift is saved already, and must not run on.
        screen.render(if (screenChange.isLeaving) 0f else Gdx.graphics.deltaTime)
        // After the screen, which asks for this frame's sounds as it draws.
        if (audioWhenBooted.isInitialized()) {
            val fixedDelta = CaptureMode.settings.takeIf { it.isActive }?.let { 1f / it.fps }
            audio.update(fixedDelta ?: Gdx.graphics.deltaTime.coerceAtMost(MAX_FADE_DELTA_SECONDS))
        }
        if (CaptureMode.settings.isActive) return
        renderContext.shapeRenderer.drawCurtain(colors { boot.curtain }, screenChange.cover)
        screenChange.update(Gdx.graphics.deltaTime.coerceAtMost(MAX_FADE_DELTA_SECONDS))
    }

    override fun dispose() {
        encounterEngine?.flush()
        super.dispose()
        if (audioWhenBooted.isInitialized()) audio.dispose()
        renderContext.dispose()
        assetManager.dispose()
    }

    private val levels: List<LevelDefinition>
        get() = assetManager.get(AssetPaths.levelCatalog, LevelCatalog::class.java).levels

    override val levelIds: List<String> get() = levels.map { it.id }

    override fun openFactoryMap() = openFactoryMap(opensMainMenu = false)

    /** Footage starts on the bare map. */
    fun openMainMenu() = openFactoryMap(opensMainMenu = !CaptureMode.settings.isActive)

    /** Forgets everything the player earned and starts over at the main menu. */
    fun resetProgress() {
        ProgressReset(saveRepository, tutorialProgressRepository, mapProgressRepository).run(levelIds)
        encounterEngine?.reset()
        openMainMenu()
    }

    fun menuPages(menu: GameMenu, onTutorialChanged: () -> Unit = {}): MenuPages = MenuPages(
        menu = menu,
        tutorial = TutorialSettings(preferencesRepository, tutorialProgressRepository),
        settings = settings,
        levels = levels,
        quit = { Gdx.app.exit() },
        onTutorialChanged = onTutorialChanged
    )

    private fun openFactoryMap(opensMainMenu: Boolean) = changeScreen {
        ensureEncounterEngineReady()
        encounterEngine?.flush()
        encounterEngine?.currentLevelId = null
        encounterEngine?.currentPlacedObjects = null
        FactoryMapScreen(this, opensMainMenu)
    }

    override fun openLevel(level: LevelDefinition) = changeScreen {
        ensureEncounterEngineReady()
        encounterEngine?.flush()
        encounterEngine?.currentLevelId = level.id
        encounterEngine?.currentPlacedObjects = null
        assetManager.load(level.shopAssetPath, ShopBlueprint::class.java)
        BootScreen(this, level)
    }

    fun loadOrCreateLevelSave(
        slotId: String,
        shopId: String,
        unlockedWorkerIds: List<String>,
        unlockedMachineIds: List<String>,
        startingCash: Int = 0
    ): GameSave {
        return saveRepository.load(slotId)
            ?: GameSave.forLevel(
                slotId = slotId,
                shopId = shopId,
                unlockedWorkerIds = unlockedWorkerIds,
                unlockedMachineIds = unlockedMachineIds,
                startingCash = startingCash
            ).also(saveRepository::save)
    }

    fun buildEvaluationContext(
        levelId: String? = null,
        placedObjects: List<PlacedShopObject>? = null
    ): EvaluationContext {
        val library = if (assetManager.isLoaded(AssetPaths.conditionLibrary))
            assetManager.get(AssetPaths.conditionLibrary, ConditionLibrary::class.java)
        else ConditionLibrary()
        val settings = CaptureMode.settings
        return EvaluationContext(
            saveRepository = saveRepository,
            encounterProgress = encounterEngine?.progress ?: encounterProgressRepository.load(),
            conditionLibrary = library,
            currentLevelId = levelId,
            placedObjects = placedObjects,
            random = if (settings.isActive) Random(settings.seed) else Random.Default,
            levelIds = loadedOrNull(AssetPaths.levelCatalog, LevelCatalog::class.java)?.levels?.map { it.id },
            dateSource = settings.dateSource
        )
    }

    /**
     * The root every persistence repository is built against, so a tainted capture run (see
     * [com.faultory.core.config.CaptureTier.isTainted]) can never touch the player's real saves,
     * encounter progress or preferences - the one invariant capture mode exists to keep. The
     * decision itself lives in [persistenceRootFor], which [CaptureIsolationTest] exercises
     * directly; this is only the live call site. Nothing outside these two should call
     * [com.faultory.core.save.SavePathResolver] directly.
     */
    private fun persistenceRoot(): String = persistenceRootFor(CaptureMode.settings)

    fun updateEncounterPlacedObjects(placedObjects: List<PlacedShopObject>?) {
        encounterEngine?.currentPlacedObjects = placedObjects
    }

    /**
     * Read through a provider rather than captured once: the catalog is queued at boot and a shop
     * floor may be built before it lands, in which case interactions use their fallback duration.
     */
    fun interactionCatalog(): InteractionCatalog? =
        if (assetManager.isLoaded(AssetPaths.interactionCatalog)) {
            assetManager.get(AssetPaths.interactionCatalog, InteractionCatalog::class.java)
        } else {
            null
        }

    /**
     * The scenery catalogs, queued at boot alongside the others. One not yet resident reads as
     * empty, which the scenery survives - it falls back to plain colours - rather than failing.
     */
    fun sceneryContent(): SceneryContent = SceneryContent(
        terrains = loadedOrNull(AssetPaths.terrainCatalog, TerrainCatalog::class.java) ?: TerrainCatalog(),
        tiles = loadedOrNull(AssetPaths.tileCatalog, TileCatalog::class.java) ?: TileCatalog(),
        walls = loadedOrNull(AssetPaths.wallCatalog, WallCatalog::class.java) ?: WallCatalog(),
        styles = loadedOrNull(AssetPaths.sceneryStyleCatalog, SceneryStyleCatalog::class.java) ?: SceneryStyleCatalog(),
        colors = colors.theme.scenery
    )

    /** Queued at boot alongside the others; not yet resident reads as no hints. */
    fun hintCatalog(): HintCatalog = loadedOrNull(AssetPaths.hintCatalog, HintCatalog::class.java) ?: HintCatalog()

    /** Without it the waves bring nobody, and the level plays on. */
    fun visitorCatalog(): VisitorCatalog =
        loadedOrNull(AssetPaths.visitorCatalog, VisitorCatalog::class.java) ?: VisitorCatalog()

    /** Without it nothing shows on an event, which the game survives. */
    fun effectCatalog(): EffectCatalog =
        loadedOrNull(AssetPaths.effectCatalog, EffectCatalog::class.java) ?: EffectCatalog()

    private fun <T> loadedOrNull(path: String, type: Class<T>): T? =
        if (assetManager.isLoaded(path)) assetManager.get(path, type) else null

    private fun ensureEncounterEngineReady() {
        if (encounterEngine != null) return
        if (!assetManager.isLoaded(AssetPaths.encounterCatalog)) return
        if (!assetManager.isLoaded(AssetPaths.conditionLibrary)) return
        if (!assetManager.isLoaded(AssetPaths.levelCatalog)) return
        encounterEngine = EncounterEngine(
            encounterCatalog = assetManager.get(AssetPaths.encounterCatalog, EncounterCatalog::class.java),
            conditionLibrary = assetManager.get(AssetPaths.conditionLibrary, ConditionLibrary::class.java),
            progressRepository = encounterProgressRepository,
            saveRepository = saveRepository,
            eventBus = eventBus,
            levelIds = levelIds,
            dateSource = CaptureMode.settings.dateSource
        )
    }

    private fun applyWindowSettings(): WindowSettings {
        val window = GdxGameWindow.takeUnless { CaptureMode.settings.isActive }
        return WindowSettings(preferencesRepository, window).also(WindowSettings::apply)
    }

    private fun drawableKeyboardLabel(keycode: Int): String? =
        keyboardLabel(keycode)?.takeIf { label -> label.all(renderContext.uiFont.data::hasGlyph) }

    /** A screen's own interface art, whose animations start with it. */
    fun interfaceArt(): InterfaceArt = InterfaceArt(colors.theme.art, artSource)

    private fun readAsset(path: String): String? =
        Gdx.files.internal(path).takeIf { it.exists() }?.readString(Charsets.UTF_8.name())

    private fun createUiFont(size: Int, texts: List<String>): BitmapFont {
        val font = colors.theme.font
        val handle = Gdx.files.internal(font.file)
        if (!handle.exists()) {
            Gdx.app.log("FaultoryGame", "UI font missing at '${font.file}', falling back to default ASCII font")
            return BitmapFont()
        }
        var generator: FreeTypeFontGenerator? = null
        try {
            generator = FreeTypeFontGenerator(handle)
            val characters = fontCharacters(texts, FreeTypeFontGenerator.DEFAULT_CHARS)
            return generator.generateFont(interfaceFontParameter(size, characters))
        } catch (e: GdxRuntimeException) {
            Gdx.app.error("FaultoryGame", "UI font '${font.file}' is broken, falling back to default ASCII font", e)
            return BitmapFont()
        } finally {
            generator?.dispose()
        }
    }

    private fun AssetManager.enqueueSkinDefinitions(fileHandleResolver: InternalFileHandleResolver) {
        val catalog = get(AssetPaths.shopCatalog, ShopCatalog::class.java)
        SkinReferences.referencedSkinIds(catalog).forEach { skinId ->
            val path = AssetPaths.skinPath(skinId)
            if (fileHandleResolver.resolve(path).exists()) {
                load(path, SkinDefinition::class.java)
            }
        }
    }

    private fun readPreferences(interfaceTexts: InterfaceTexts) {
        settings = PlayerSettings(
            window = applyWindowSettings(),
            sound = SoundSettings(preferencesRepository),
            keys = KeyBindings(preferencesRepository, ::drawableKeyboardLabel)
        )
        LocaleManager.init(
            texts = interfaceTexts,
            translations = CatalogTranslations(::readAsset),
            initialLocale = SupportedLocale.resolve(preferencesRepository.load().localeTag),
            persist = preferencesRepository::rememberLocale
        )
    }

    private companion object {
        /** A fade must not jump over a slow load. */
        const val MAX_FADE_DELTA_SECONDS = 0.1f
    }
}
