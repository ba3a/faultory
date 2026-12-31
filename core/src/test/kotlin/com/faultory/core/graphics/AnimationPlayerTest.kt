package com.faultory.core.graphics

import com.faultory.core.shop.Orientation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertNull

class AnimationPlayerTest {
    @Test
    fun `advance tracks elapsed per id while action stays the same`() {
        val player = AnimationPlayer()

        assertEquals(
            AnimationState(SpriteAction.IDLE.id, Orientation.NORTH, 0f),
            player.advance("worker-1", SpriteAction.IDLE.id, Orientation.NORTH, 0.25f)
        )
        assertEquals(
            AnimationState(SpriteAction.IDLE.id, Orientation.WEST, 0.25f),
            player.advance("worker-1", SpriteAction.IDLE.id, Orientation.WEST, 0.25f)
        )
        assertEquals(
            AnimationState(SpriteAction.IDLE.id, Orientation.SOUTH, 0f),
            player.advance("worker-2", SpriteAction.IDLE.id, Orientation.SOUTH, 1f)
        )
    }

    @Test
    fun `an id's clock is one object, advanced in place`() {
        val player = AnimationPlayer()

        val first = player.advance("worker-1", SpriteAction.IDLE.id, Orientation.NORTH, 0.25f)
        val second = player.advance("worker-1", SpriteAction.IDLE.id, Orientation.NORTH, 0.25f)

        // Deliberate: the player owns one state per id and updates it, so nothing may hold a state
        // past the frame it read it in. Callers read it and draw within the same frame.
        assertSame(first, second)
        assertEquals(0.25f, first.elapsed)
    }

    @Test
    fun `advance resets elapsed when the action changes`() {
        val player = AnimationPlayer()

        player.advance("machine-1", SpriteAction.IDLE.id, Orientation.NORTH, 0.25f)
        player.advance("machine-1", SpriteAction.IDLE.id, Orientation.NORTH, 0.25f)

        val changed = player.advance("machine-1", SpriteAction.WORKING.id, Orientation.EAST, 0.5f)

        assertEquals(AnimationState(SpriteAction.WORKING.id, Orientation.EAST, 0f), changed)
    }

    @Test
    fun `region name loops when the clip is looping`() {
        val player = AnimationPlayer()
        val clip = clip(loop = true)

        val region = player.regionName(
            clip,
            AnimationState(SpriteAction.WALK.id, Orientation.NORTH, elapsed = 0.3f)
        )

        assertEquals("north_0", region)
    }

    @Test
    fun `region name clamps to the last frame when the clip does not loop`() {
        val player = AnimationPlayer()
        val clip = clip(loop = false)

        val region = player.regionName(
            clip,
            AnimationState(SpriteAction.WALK.id, Orientation.NORTH, elapsed = 1.2f)
        )

        assertEquals("north_2", region)
    }

    @Test
    fun `region name returns null when no frames exist for the orientation`() {
        val player = AnimationPlayer()
        val clip = ActionClip(
            frames = mapOf(Orientation.SOUTH to listOf("south_0"))
        )

        val region = player.regionName(
            clip,
            AnimationState(SpriteAction.IDLE.id, Orientation.NORTH, elapsed = 0f)
        )

        assertNull(region)
    }

    @Test
    fun `a clip with its own frame duration overrides the default`() {
        val player = AnimationPlayer()
        val slow = ActionClip(
            frames = mapOf(Orientation.NORTH to listOf("north_0", "north_1", "north_2")),
            frameDurationSeconds = 0.4f
        )

        assertEquals("north_0", player.regionName(slow, Orientation.NORTH, elapsed = 0.3f))
        assertEquals("north_1", player.regionName(slow, Orientation.NORTH, elapsed = 0.5f))
    }

    @Test
    fun `endFrame drops clocks that were not advanced`() {
        val player = AnimationPlayer()
        player.advance("product-1", SpriteAction.IDLE.id, Orientation.NORTH, 0.25f)
        player.advance("product-2", SpriteAction.IDLE.id, Orientation.NORTH, 0.25f)
        player.endFrame()

        player.advance("product-2", SpriteAction.IDLE.id, Orientation.NORTH, 0.25f)
        player.endFrame()

        val revived = player.advance("product-1", SpriteAction.IDLE.id, Orientation.NORTH, 0.25f)
        val survivor = player.advance("product-2", SpriteAction.IDLE.id, Orientation.NORTH, 0.25f)

        assertEquals(0f, revived.elapsed)
        assertEquals(0.5f, survivor.elapsed)
    }

    @Test
    fun `the clock keeps running when only the resolved orientation changes`() {
        val player = AnimationPlayer()
        player.advance("worker-1", SpriteAction.WALK.id, Orientation.NORTH, 0.25f)

        val turned = player.advance("worker-1", SpriteAction.WALK.id, Orientation.EAST, 0.25f)

        assertEquals(0.25f, turned.elapsed)
    }

    @Test
    fun `frameIndexFor loops and clamps the same way region name does`() {
        val player = AnimationPlayer()
        val looping = clip(loop = true)
        val clamped = clip(loop = false)

        assertEquals(0, player.frameIndexFor(looping, Orientation.NORTH, elapsed = 0.3f))
        assertEquals(1, player.frameIndexFor(looping, Orientation.NORTH, elapsed = 0.4f))
        assertEquals(2, player.frameIndexFor(clamped, Orientation.NORTH, elapsed = 1.2f))
    }

    @Test
    fun `a clip with a stride follows the distance walked and not the time`() {
        val player = AnimationPlayer()
        val walk = clip(loop = true).copy(strideLength = 30f)
        fun frameAt(distance: Float?) = player.frameIndexFor(walk, Orientation.NORTH, elapsed = 0.1f, distance)

        assertEquals(listOf<Int?>(0, 1, 2, 0), listOf(5f, 15f, 25f, 35f).map(::frameAt))
        assertEquals(1.5f, player.cyclesFor(walk, Orientation.NORTH, elapsed = 9f, distance = 45f))
        assertEquals(1, frameAt(null))
    }

    @Test
    fun `an odometer adds up the way walked and forgets what is gone`() {
        val odometer = Odometer()
        assertEquals(0f, odometer.moveTo("a", 10f, 10f))
        assertEquals(5f, odometer.moveTo("a", 13f, 14f))
        assertEquals(10f, odometer.moveTo("a", 10f, 10f))
        odometer.endFrame()
        odometer.endFrame()
        assertEquals(0f, odometer.moveTo("a", 50f, 50f))
    }

    @Test
    fun `frameIndexFor returns null when no frames exist for the orientation`() {
        val player = AnimationPlayer()

        assertNull(player.frameIndexFor(clip(loop = true), Orientation.EAST, elapsed = 0f))
    }

    private fun clip(loop: Boolean): ActionClip {
        return ActionClip(
            frames = mapOf(
                Orientation.NORTH to listOf("north_0", "north_1", "north_2"),
                Orientation.SOUTH to listOf("south_0", "south_1", "south_2")
            ),
            loop = loop
        )
    }
}
