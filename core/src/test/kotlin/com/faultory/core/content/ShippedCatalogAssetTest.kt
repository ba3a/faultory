package com.faultory.core.content

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.g2d.TextureAtlas.TextureAtlasData
import com.faultory.core.TestAssets
import com.faultory.core.assets.AssetPaths
import com.faultory.core.config.FaultoryJson
import com.faultory.core.encounters.Condition
import com.faultory.core.graphics.SkinDefinition
import com.faultory.core.graphics.SkinFrameResolver
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.CatalogTranslations
import com.faultory.core.i18n.SupportedLocale
import com.faultory.core.i18n.useShippedLocales
import com.faultory.core.shop.Orientation
import java.util.Locale
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The shipped product, machine and level catalogs say what the robot-parts factory makes, and
 * their names, skins and atlases follow the ids. A broken skin or text reference does not crash
 * the game - it degrades to a shape or a raw id - so only a test notices it.
 */
class ShippedCatalogAssetTest {
    private val content = FileSystemContentSource(TestAssets.root).load()
    private val translations = CatalogTranslations({ path ->
        TestAssets.root.resolve(path).takeIf { it.exists() }?.readText()
    })
    private val russian = Locale.forLanguageTag("ru")

    @BeforeTest
    fun setUp() = useShippedLocales()

    @Test
    fun `the wheel press upgrades only to the auto wheel press and both make wheels`() {
        val press = machine("wheel-press")
        assertEquals(listOf("auto-wheel-press"), assertNotNull(press.upgradeTree).upgradeIds())
        assertEquals("wheel", press.recipe?.outputProductId)
        assertEquals("wheel", machine("auto-wheel-press").recipe?.outputProductId)
    }

    @Test
    fun `the servo station builds a servo from a spring and a gear`() {
        val recipe = assertNotNull(machine("servo-station").recipe)
        assertEquals(listOf(RecipeInput("spring", 1), RecipeInput("gear", 1)), recipe.inputs)
        assertEquals("servo", recipe.outputProductId)
        assertEquals("gear", machine("gear-mill").recipe?.outputProductId)
    }

    @Test
    fun `the weight checker accepts gears and servos`() {
        assertEquals(listOf("gear", "servo"), machine("weight-checker").productIds)
    }

    @Test
    fun `camera gates and worker QA accept springs`() {
        listOf("camera-gate", "spectral-camera-gate", "multi-angle-camera-gate").forEach {
            assertTrue("spring" in machine(it).productIds, it)
        }
        content.shopCatalog.workers.forEach { worker ->
            val qa = worker.profileFor(WorkerRole.QA) ?: return@forEach
            assertTrue("spring" in qa.acceptedProductIds, worker.id)
        }
    }

    @Test
    fun `Spring Shop supplies Servo Rush`() {
        val servoRush = content.levelCatalog.levels.single { it.id == "servo-rush" }
        assertEquals(listOf("spring-shop"), servoRush.supplyingLevelIds)
        assertEquals(listOf("servo"), servoRush.targetProductIds)
    }

    @Test
    fun `each blueprint carries the id of its level`() {
        content.levelCatalog.levels.forEach { level ->
            assertEquals(level.id, content.blueprintFor(level).id)
        }
    }

    @Test
    fun `each machine has its own skin`() {
        val shared = content.shopCatalog.machines.groupBy { it.skin }.filterValues { it.size > 1 }
        assertTrue(shared.isEmpty(), "machines sharing a skin: ${shared.mapValues { (_, list) -> list.map { it.id } }}")
    }

    @Test
    fun `wheel and wheel press art resolves to regions of an atlas with a page on disk`() {
        val wheel = content.shopCatalog.products.single { it.id == "wheel" }
        assertArtResolves(wheel.skin, SpriteAction.IDLE)
        assertArtResolves(machine("wheel-press").skin, SpriteAction.WORKING)
    }

    @Test
    fun `every walk cycle has a stride, so no foot slips`() {
        val moving = listOf(SpriteAction.WALK, SpriteAction.CARRY, SpriteAction.PURSUE, SpriteAction.LOAD)
        val skins = TestAssets.root.resolve("skins").toFile()
            .listFiles { file -> file.name.startsWith("worker_") }.orEmpty()
        val sliding = skins.flatMap { file ->
            val skin = FaultoryJson.instance.decodeFromString(SkinDefinition.serializer(), file.readText())
            moving.filter { action -> skin.actions[action.id]?.let { (it.strideLength ?: 0f) <= 0f } == true }
                .map { "${file.name}: ${it.id}" }
        }
        assertTrue(skins.isNotEmpty())
        assertEquals(emptyList(), sliding)
    }

    @Test
    fun `names match the robot-parts theme in both languages`() {
        val expected = mapOf(
            (CatalogMessageKey.PRODUCT_DISPLAYNAME to "wheel") to ("Wheel" to "Колесо"),
            (CatalogMessageKey.PRODUCT_DISPLAYNAME to "gear") to ("Gear" to "Шестерня"),
            (CatalogMessageKey.PRODUCT_DISPLAYNAME to "servo") to ("Servo" to "Сервопривод"),
            (CatalogMessageKey.MACHINE_DISPLAYNAME to "wheel-press") to ("Wheel Press" to "Колёсный пресс"),
            (CatalogMessageKey.MACHINE_DISPLAYNAME to "gear-mill") to ("Gear Mill" to "Зуборезный станок"),
            (CatalogMessageKey.MACHINE_DISPLAYNAME to "auto-wheel-press") to
                ("Auto Wheel Press" to "Автоматический колёсный пресс"),
            (CatalogMessageKey.MACHINE_DISPLAYNAME to "servo-station") to
                ("Servo Station" to "Станция сборки сервоприводов"),
            (CatalogMessageKey.PRODUCT_DISPLAYNAME to "spring") to ("Spring" to "Пружина"),
            (CatalogMessageKey.MACHINE_DISPLAYNAME to "spring-coiler") to ("Spring Coiler" to "Пружинный станок"),
            (CatalogMessageKey.LEVEL_DISPLAYNAME to "spring-shop") to ("Spring Shop" to "Пружинный цех"),
            (CatalogMessageKey.LEVEL_DISPLAYNAME to "gear-hall") to ("Gear Hall" to "Цех шестерён"),
            (CatalogMessageKey.LEVEL_DISPLAYNAME to "wheel-works") to ("Wheel Works" to "Колёсный цех"),
            (CatalogMessageKey.LEVEL_DISPLAYNAME to "servo-rush") to ("Servo Rush" to "Срочные сервоприводы")
        )
        expected.forEach { (message, names) ->
            val (key, id) = message
            assertEquals(names.first, translations.resolve(key, id, SupportedLocale.fallback))
            // A gap in Russian shows the fallback name.
            val shown = translations.resolve(key, id, russian)
            assertTrue(shown == names.second || shown == names.first, "$id: $shown")
        }
    }

    @Test
    fun `every locked level has a hint in both languages`() {
        content.levelCatalog.levels.filter { it.unlockCondition != Condition.Always }.forEach { level ->
            listOf(SupportedLocale.fallback, russian).forEach { locale ->
                val hint = translations.resolve(CatalogMessageKey.LEVEL_LOCKED_HINT, level.id, locale)
                assertTrue(hint != level.id, "${level.id} $locale")
            }
        }
    }

    private fun machine(id: String): MachineSpec =
        assertNotNull(content.shopCatalog.machines.singleOrNull { it.id == id }, "machine '$id'")

    private fun assertArtResolves(skinId: String, action: SpriteAction) {
        val skin = FaultoryJson.instance.decodeFromString(
            SkinDefinition.serializer(),
            TestAssets.root.resolve(AssetPaths.skinPath(skinId)).readText()
        )
        val atlasFile = FileHandle(TestAssets.root.resolve(skin.atlas).toFile())
        val atlas = TextureAtlasData(atlasFile, atlasFile.parent(), false)
        atlas.pages.forEach { assertTrue(it.textureFile.exists(), "atlas page ${it.textureFile}") }
        val regions = atlas.regions.map { it.name }.toSet()

        Orientation.entries.forEach { orientation ->
            val resolution =
                assertNotNull(SkinFrameResolver.resolve(skin, action.id, orientation), "$skinId $orientation")
            val frames = resolution.clip.frames.getValue(resolution.orientation)
            assertTrue(regions.containsAll(frames), "$skinId $orientation frames $frames are not all in ${skin.atlas}")
        }
    }
}
