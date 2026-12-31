package com.faultory.core

import com.badlogic.gdx.Game
import com.badlogic.gdx.utils.GdxRuntimeException
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.assets.AssetManager
import com.badlogic.gdx.assets.loaders.resolvers.InternalFileHandleResolver
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.FreeTypeFontParameter
import com.faultory.core.assets.AssetPaths
import com.faultory.core.assets.RequiredAssetFailure
import com.faultory.core.capture.defaultPreferencesFor
import com.faultory.core.capture.persistenceRootFor
import com.faultory.core.config.CaptureMode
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
import com.faultory.core.content.WallCatalog
import com.faultory.core.content.WallCatalogAssetLoader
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
import com.faultory.core.save.SaveRepository
import com.faultory.core.save.TutorialProgressRepository
import com.faultory.core.scenery.SceneryContent
import com.faultory.core.screens.BootScreen
import com.faultory.core.screens.FactoryMapScreen
import com.faultory.core.screens.worldview.InterfaceArt
import com.faultory.core.screens.shopfloor.ShiftLifecycleHost
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopBlueprintAssetLoader
import com.faultory.core.theme.ThemeColors
import com.faultory.core.theme.UiTheme
import com.faultory.core.theme.fontCharacters
import com.faultory.core.theme.readUiTheme
import com.faultory.core.tutorial.HintCatalog
import com.faultory.core.tutorial.HintCatalogAssetLoader
import kotlin.random.Random
import kotlin.text.Charsets

class FaultoryGame : Game(), ShiftLifecycleHost {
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

    /** Interface art, shared so that a missing skin is reported once. */
    private val artSource: ArtSource by lazy {
        SkinArtSource(skinRegistry::get, skinRegistry::atlas) { skinId ->
            Gdx.app.error("FaultoryGame", "Interface art '$skinId' is missing; the shape is drawn instead.")
        }
    }

    /** The interface theme, read before the first draw. */
    lateinit var colors: ThemeColors
        private set

    val eventBus: EventBus = EventBus()

    /** Without the map no level can be reached, so boot stops on this. */
    val factoryMapFailure = RequiredAssetFailure(AssetPaths.factoryMap)

    private lateinit var encounterProgressRepository: EncounterProgressRepository
    private var encounterEngine: EncounterEngine? = null

    override fun create() {
        SupportedLocale.load(::readAsset)
        val interfaceTexts = InterfaceTexts(::readAsset)
        colors = ThemeColors(readUiTheme(::readAsset))
        renderContext = RenderContext(
            spriteBatch = SpriteBatch(),
            uiFont = createUiFont(colors.theme.font, gameTexts(::readAsset, interfaceTexts)),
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
        val preferences = preferencesRepository.load()
        LocaleManager.init(
            texts = interfaceTexts,
            translations = CatalogTranslations(::readAsset),
            initialLocale = SupportedLocale.resolve(preferences.localeTag),
            persist = preferencesRepository::rememberLocale
        )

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
            setLoader(TerrainCatalog::class.java, TerrainCatalogAssetLoader(fileHandleResolver))
            setLoader(TileCatalog::class.java, TileCatalogAssetLoader(fileHandleResolver))
            setLoader(WallCatalog::class.java, WallCatalogAssetLoader(fileHandleResolver))
            setLoader(SceneryStyleCatalog::class.java, SceneryStyleCatalogAssetLoader(fileHandleResolver))
            setLoader(HintCatalog::class.java, HintCatalogAssetLoader(fileHandleResolver))
            setLoader(FactoryMap::class.java, FactoryMapAssetLoader(fileHandleResolver))
            load(AssetPaths.levelCatalog, LevelCatalog::class.java)
            load(AssetPaths.shopCatalog, ShopCatalog::class.java)
            load(AssetPaths.conditionLibrary, ConditionLibrary::class.java)
            load(AssetPaths.encounterCatalog, EncounterCatalog::class.java)
            load(AssetPaths.interactionCatalog, InteractionCatalog::class.java)
            load(AssetPaths.terrainCatalog, TerrainCatalog::class.java)
            load(AssetPaths.tileCatalog, TileCatalog::class.java)
            load(AssetPaths.wallCatalog, WallCatalog::class.java)
            load(AssetPaths.sceneryStyleCatalog, SceneryStyleCatalog::class.java)
            load(AssetPaths.hintCatalog, HintCatalog::class.java)
            load(AssetPaths.factoryMap, FactoryMap::class.java)
            finishLoadingAsset<ShopCatalog>(AssetPaths.shopCatalog)
            enqueueSkinDefinitions(fileHandleResolver)
        }
        skinRegistry = SkinRegistry(assetManager)

        setScreen(BootScreen(this))
    }

    override fun dispose() {
        encounterEngine?.flush()
        super.dispose()
        renderContext.dispose()
        assetManager.dispose()
    }

    override val levelIds: List<String>
        get() = assetManager.get(AssetPaths.levelCatalog, LevelCatalog::class.java).levels.map { it.id }

    override fun openFactoryMap() {
        ensureEncounterEngineReady()
        encounterEngine?.flush()
        encounterEngine?.currentLevelId = null
        encounterEngine?.currentPlacedObjects = null
        setScreen(FactoryMapScreen(this))
    }

    override fun openLevel(level: LevelDefinition) {
        ensureEncounterEngineReady()
        encounterEngine?.flush()
        encounterEngine?.currentLevelId = level.id
        encounterEngine?.currentPlacedObjects = null
        assetManager.load(level.shopAssetPath, ShopBlueprint::class.java)
        setScreen(BootScreen(this, level))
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

    /** A screen's own interface art, whose animations start with it. */
    fun interfaceArt(): InterfaceArt = InterfaceArt(colors.theme.art, artSource)

    private fun readAsset(path: String): String? =
        Gdx.files.internal(path).takeIf { it.exists() }?.readString(Charsets.UTF_8.name())

    private fun createUiFont(font: UiTheme.Font, texts: List<String>): BitmapFont {
        val handle = Gdx.files.internal(font.file)
        if (!handle.exists()) {
            Gdx.app.log("FaultoryGame", "UI font missing at '${font.file}', falling back to default ASCII font")
            return BitmapFont()
        }
        var generator: FreeTypeFontGenerator? = null
        try {
            generator = FreeTypeFontGenerator(handle)
            val parameter = FreeTypeFontParameter().apply {
                size = font.size
                characters = fontCharacters(texts, FreeTypeFontGenerator.DEFAULT_CHARS)
                minFilter = com.badlogic.gdx.graphics.Texture.TextureFilter.Nearest
                magFilter = com.badlogic.gdx.graphics.Texture.TextureFilter.Nearest
                mono = true
                hinting = FreeTypeFontGenerator.Hinting.None
            }
            return generator.generateFont(parameter)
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
}
