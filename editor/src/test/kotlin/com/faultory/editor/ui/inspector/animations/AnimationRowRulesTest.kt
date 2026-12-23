package com.faultory.editor.ui.inspector.animations

import com.faultory.core.graphics.ActionClip
import com.faultory.core.graphics.SkinDefinition
import com.faultory.core.graphics.SocketClip
import com.faultory.core.graphics.SocketNames
import com.faultory.core.graphics.SocketPoint
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.shop.Orientation
import com.faultory.editor.graphics.RotoClipManifest
import com.faultory.editor.graphics.SkinConvention
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnimationRowRulesTest {

    private val walk = SpriteAction.WALK.id
    private val idle = SpriteAction.IDLE.id
    private val hands = SocketNames.HANDS
    private val clip = ActionClip(frames = mapOf(Orientation.EAST to listOf("a", "b")))
    private lateinit var rawDir: Path

    @BeforeTest
    fun setUp() {
        rawDir = createTempDirectory("animation-rows-")
    }

    @AfterTest
    fun tearDown() {
        rawDir.toFile().deleteRecursively()
    }

    @Test
    fun `a roto manifest in any facing makes that row read-only and no other`() {
        val directory = SkinConvention.orientationDirectory(rawDir, "s", walk, Orientation.WEST).createDirectories()
        directory.resolve(RotoClipManifest.FILE_NAME).writeText("{}")

        val access = timingAccess(clip, rawDir, "s", walk)

        assertTrue(access is TimingAccess.ReadOnly)
        assertTrue(RotoClipManifest.FILE_NAME in access.reason)
        assertEquals(TimingAccess.Editable, timingAccess(clip, rawDir, "s", idle))
    }

    @Test
    fun `a row without a clip has nothing to time`() {
        assertEquals(TimingAccess.NoClip, timingAccess(null, rawDir, "s", walk))
    }

    @Test
    fun `an empty duration is the default and only values above zero are accepted`() {
        assertEquals(DurationInput.Valid(null), parseFrameDuration("  "))
        assertEquals(DurationInput.Valid(0.25f), parseFrameDuration(" 0.25 "))
        listOf("0", "-1", "abc", "NaN", "Infinity").forEach {
            assertEquals(DurationInput.Invalid, parseFrameDuration(it), it)
        }
    }

    @Test
    fun `the marker comes from the action first and then from the skin`() {
        val own = SocketClip(byOrientation = mapOf(Orientation.EAST to SocketPoint(1f, 1f)))
        val skin = SkinDefinition(
            atlas = "x",
            actions = mapOf(walk to clip.copy(sockets = mapOf(hands to own)), idle to clip),
            sockets = mapOf(hands to SocketPoint(9f, 9f)),
        )

        assertEquals(
            SocketMarker(SocketPoint(1f, 1f), SocketScope.ACTION),
            socketMarker(skin, walk, Orientation.EAST, hands, frameIndex = 0),
        )
        assertEquals(
            SocketMarker(SocketPoint(9f, 9f), SocketScope.SKIN),
            socketMarker(skin, idle, Orientation.EAST, hands, frameIndex = 0),
        )
        assertNull(socketMarker(skin, idle, Orientation.EAST, "other", frameIndex = 0))
    }

    @Test
    fun `only a socket that the scope holds can be removed`() {
        val own = SocketClip(byFrame = mapOf(Orientation.EAST to listOf(SocketPoint(1f, 1f))))
        val skin = SkinDefinition(atlas = "x", actions = mapOf(walk to clip.copy(sockets = mapOf(hands to own))))
        val skinWide = SkinDefinition(atlas = "x", actions = emptyMap(), sockets = mapOf(hands to SocketPoint(9f, 9f)))

        assertTrue(holdsSocket(skin, SocketScope.ACTION, walk, Orientation.EAST, hands))
        assertFalse(holdsSocket(skin, SocketScope.ACTION, walk, Orientation.WEST, hands))
        assertFalse(holdsSocket(skin, SocketScope.SKIN, walk, Orientation.EAST, hands))
        assertTrue(holdsSocket(skinWide, SocketScope.SKIN, walk, Orientation.EAST, hands))
        assertFalse(holdsSocket(skinWide, SocketScope.ACTION, walk, Orientation.EAST, hands))
    }
}
