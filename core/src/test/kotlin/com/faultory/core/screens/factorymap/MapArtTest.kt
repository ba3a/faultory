package com.faultory.core.screens.factorymap

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.TextureData
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.faultory.core.config.DebugFlags
import com.faultory.core.graphics.ActionClip
import com.faultory.core.graphics.SkinDefinition
import com.faultory.core.graphics.SkinFrameLookup
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.shop.BeltTileShape
import com.faultory.core.shop.BeltTileInfo
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.TileCoordinate
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MapArtTest {
    private var previousGl: GL20? = null
    private var previousGraphics: Graphics? = null
    private var wasForcingShapes = false
    private lateinit var atlas: NamedAtlas

    @BeforeTest
    fun setUp() {
        previousGl = Gdx.gl
        previousGraphics = Gdx.graphics
        wasForcingShapes = DebugFlags.forceShapeRendering
        DebugFlags.forceShapeRendering = false
        // A texture asks GL for a handle and graphics for extensions; answering nothing is enough.
        Gdx.gl = answersNothing(GL20::class.java)
        Gdx.graphics = answersNothing(Graphics::class.java)
        atlas = NamedAtlas(Texture(BlankData))
    }

    @AfterTest
    fun tearDown() {
        Gdx.gl = previousGl
        Gdx.graphics = previousGraphics
        DebugFlags.forceShapeRendering = wasForcingShapes
    }

    @Test
    fun `an authored building or prop skin gives its region`() {
        val art = art(skin(SpriteAction.IDLE, SpriteAction.WORKING, SpriteAction.LOCKED))

        assertEquals("idle_0", art.building("a", SKIN, isLocked = false, isWorking = false, 0f).regionName())
        assertEquals("working_0", art.building("b", SKIN, isLocked = false, isWorking = true, 0f).regionName())
        assertEquals("locked_0", art.building("c", SKIN, isLocked = true, isWorking = true, 0f).regionName())
        assertEquals("idle_0", art.prop("tree", SKIN, 0f).regionName())
    }

    @Test
    fun `a skin with no definition, atlas or clip draws a shape`() {
        assertNull(art(skin(SpriteAction.IDLE)).prop("tree", "unknown", 0f))
        assertNull(art(skin(SpriteAction.IDLE).copy(atlas = "missing.atlas")).prop("tree", SKIN, 0f))
        assertNull(art(skin()).building("a", SKIN, isLocked = false, isWorking = false, 0f))
    }

    @Test
    fun `forced shape rendering hides authored art`() {
        DebugFlags.forceShapeRendering = true

        assertNull(art(skin(SpriteAction.IDLE)).prop("tree", SKIN, 0f))
    }

    @Test
    fun `a working building and a running belt advance`() {
        val art = art(skin(SpriteAction.WORKING, SpriteAction.BELT_STRAIGHT))
        fun building() = art.building("a", SKIN, isLocked = false, isWorking = true, STEP).regionName()
        fun belt() = art.belt(BELT, isRunning = true, STEP).regionName()

        assertEquals("working_0", building())
        assertEquals("working_1", building())
        assertEquals("${SpriteAction.BELT_STRAIGHT.id}_0", belt())
        assertEquals("${SpriteAction.BELT_STRAIGHT.id}_1", belt())
    }

    @Test
    fun `a locked building and a stopped belt keep their first frame`() {
        val art = art(skin(SpriteAction.LOCKED, SpriteAction.BELT_STRAIGHT))
        fun building() = art.building("a", SKIN, isLocked = true, isWorking = false, STEP).regionName()
        fun belt() = art.belt(BELT, isRunning = false, STEP).regionName()

        repeat(2) {
            assertEquals("locked_0", building())
            assertEquals("${SpriteAction.BELT_STRAIGHT.id}_0", belt())
        }
    }

    private fun <T> answersNothing(type: Class<T>): T = type.cast(
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
            when (method.returnType) {
                Int::class.javaPrimitiveType -> 0
                Boolean::class.javaPrimitiveType -> false
                else -> null
            }
        }
    )

    private fun art(definition: SkinDefinition) = MapArt(
        definitionLookup = { if (it == SKIN) definition else null },
        frameLookup = SkinFrameLookup({ path -> atlas.takeIf { path == ATLAS } })
    )

    private fun skin(vararg actions: SpriteAction) = SkinDefinition(
        atlas = ATLAS,
        actions = actions.associate { action ->
            action.id to ActionClip(
                frames = mapOf(Orientation.SOUTH to listOf("${action.id}_0", "${action.id}_1")),
                frameDurationSeconds = FRAME_SECONDS
            )
        }
    )

    private fun TextureRegion?.regionName(): String? =
        (this as? TextureAtlas.AtlasRegion)?.name

    /** Has every region it is asked for, named as asked. */
    private class NamedAtlas(private val texture: Texture) : TextureAtlas() {
        override fun findRegion(name: String): AtlasRegion =
            AtlasRegion(texture, 0, 0, 1, 1).also { it.name = name }
    }

    private object BlankData : TextureData {
        override fun getType() = TextureData.TextureDataType.Custom
        override fun isPrepared() = true
        override fun prepare() = Unit
        override fun consumePixmap(): Pixmap = error("custom data has no pixmap")
        override fun disposePixmap() = false
        override fun consumeCustomData(target: Int) = Unit
        override fun getWidth() = 1
        override fun getHeight() = 1
        override fun getFormat() = Pixmap.Format.RGBA8888
        override fun useMipMaps() = false
        override fun isManaged() = false
    }

    private companion object {
        const val SKIN = "skin"
        const val ATLAS = "skin.atlas"
        const val FRAME_SECONDS = 0.1f
        const val STEP = 0.15f
        val BELT = MapBeltArt(
            MapBeltTile("belt", TileCoordinate(0, 0), BeltTileInfo(Orientation.SOUTH, BeltTileShape.STRAIGHT, SKIN))
        )
    }
}
