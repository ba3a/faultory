package com.faultory.editor.graphics

import com.faultory.core.graphics.ActionClip
import com.faultory.core.graphics.SkinDefinition
import com.faultory.core.graphics.SocketClip
import com.faultory.core.graphics.SocketNames
import com.faultory.core.graphics.SocketPoint
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.graphics.SpritePart
import com.faultory.core.shop.Orientation
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SkinStateServiceTimingTest {

    private val walk = SpriteAction.WALK.id
    private lateinit var assetsRoot: Path
    private lateinit var service: SkinStateService

    private val clip = ActionClip(
        frames = mapOf(Orientation.EAST to listOf("walk_east_000", "walk_east_001")),
        sockets = mapOf(
            SocketNames.HANDS to SocketClip(byOrientation = mapOf(Orientation.EAST to SocketPoint(1f, 2f))),
        ),
        parts = mapOf("near_arm" to SpritePart(depth = 2f)),
    )
    private val skin = SkinDefinition(atlas = "textures/test.atlas", actions = mapOf(walk to clip))

    @BeforeTest
    fun setUp() {
        assetsRoot = createTempDirectory("skin-timing-service-")
        service = SkinStateService(assetsRoot)
    }

    @AfterTest
    fun tearDown() {
        assetsRoot.toFile().deleteRecursively()
    }

    @Test
    fun `setting loop and frame duration keeps frames, sockets and parts`() {
        val timed = service.setFrameDuration(service.setLoop(skin, walk, false), walk, 0.25f)

        assertEquals(clip.copy(loop = false, frameDurationSeconds = 0.25f), timed.actions[walk])
    }

    @Test
    fun `a cleared frame duration is the default again and survives a save`() {
        val cleared = service.setFrameDuration(service.setFrameDuration(skin, walk, 0.25f), walk, null)
        service.save("s", service.setLoop(cleared, walk, false))

        val loaded = service.load("s")!!.actions.getValue(walk)
        assertNull(loaded.frameDurationSeconds)
        assertEquals(false, loaded.loop)
        assertTrue("\"loop\": false" in service.skinJsonPath("s").readText())
    }

    @Test
    fun `a stride is set and cleared, and survives a save`() {
        val strided = service.setStrideLength(skin, walk, 32f)
        service.save("s", strided)

        assertEquals(32f, service.load("s")!!.actions.getValue(walk).strideLength)
        assertEquals(skin, service.setStrideLength(strided, walk, null))
    }

    @Test
    fun `timing an action without a clip changes nothing`() {
        assertEquals(skin, service.setLoop(skin, SpriteAction.IDLE.id, false))
        assertEquals(skin, service.setFrameDuration(skin, SpriteAction.IDLE.id, 1f))
    }

    @Test
    fun `a skin-wide socket is set and removed without touching the actions`() {
        val placed = service.setSkinSocket(skin, SocketNames.HANDS, SocketPoint(3f, 4f))

        assertEquals(mapOf(SocketNames.HANDS to SocketPoint(3f, 4f)), placed.sockets)
        assertEquals(skin.actions, placed.actions)
        assertEquals(skin, service.setSkinSocket(placed, SocketNames.HANDS, null))
    }

    @Test
    fun `removing an action socket also drops its per-frame points for that facing`() {
        val socket = SocketClip(byFrame = mapOf(Orientation.EAST to listOf(SocketPoint(1f, 1f))))
        val perFrame = skin.copy(actions = mapOf(walk to clip.copy(sockets = mapOf(SocketNames.HANDS to socket))))

        val removed = service.setSocket(perFrame, walk, Orientation.EAST, SocketNames.HANDS, null)

        assertTrue(removed.actions.getValue(walk).sockets.isEmpty())
    }
}
