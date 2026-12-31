package com.faultory.core.screens.shopfloor

import com.faultory.core.audio.ActionCue
import com.faultory.core.audio.CueMoment
import com.faultory.core.audio.EventSound
import com.faultory.core.audio.SoundCatalog
import com.faultory.core.audio.SoundLayer
import com.faultory.core.audio.SoundPlace
import com.faultory.core.audio.SoundPlayer
import com.faultory.core.audio.SoundSpec
import com.faultory.core.encounters.ProductPlacedOnBeltEvent
import com.faultory.core.encounters.ProductPickedUpEvent
import com.faultory.core.screens.worldview.CameraBounds
import com.faultory.core.screens.worldview.CameraRig
import com.faultory.core.screens.worldview.CameraShot
import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopFloorSnapshot
import com.faultory.core.shop.TileCoordinate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShopFloorSoundsTest {
    private val played = mutableListOf<Pair<String, SoundPlace>>()
    private val held = mutableListOf<String>()
    private val player = object : SoundPlayer {
        override fun play(soundId: String, place: SoundPlace) {
            played += soundId to place
        }

        override fun hold(loopId: String, place: SoundPlace) {
            held += loopId
        }
    }
    private val catalog = SoundCatalog(
        sounds = listOf(
            SoundSpec("step", SoundLayer.WORKERS, listOf("step")),
            SoundSpec("drop", SoundLayer.MACHINERY, listOf("drop")),
            SoundSpec("chime", SoundLayer.INTERFACE, listOf("chime"))
        ),
        eventSounds = listOf(EventSound("product.placedOnBelt", "drop"), EventSound("product.pickedUp", "chime")),
        actionCues = listOf(
            ActionCue("walk", "step", moments = listOf(CueMoment(0f), CueMoment(0.5f)), cycleSeconds = 1f)
        ),
        beltLoop = "belts",
        roomLoop = "room"
    )
    private val walker = PlacedShopObject.Worker(
        id = "walker",
        catalogId = "line-inspector",
        position = TileCoordinate(5, 9),
        movementPath = listOf(TileCoordinate(6, 9))
    )
    private val shopFloor = ShopFloor(
        blueprint = ShopBlueprint(
            id = "sound-test",
            qualityThresholdPercent = 90f,
            shiftLengthSeconds = 60f,
            conveyorBelts = listOf(
                ConveyorBelt(id = "belt-1", checkpoints = listOf(TileCoordinate(5, 10), TileCoordinate(9, 10)))
            )
        ),
        machineSpecsById = emptyMap(),
        snapshot = ShopFloorSnapshot(placements = listOf(walker))
    )
    private var cycles = 0f
    private val geometry = ShopFloorGeometry(shopFloor)
    private val sounds = ShopFloorSounds(catalog, player, { x, _ -> SoundPlace(1f, x) }, shopFloor, geometry) { cycles }
    private val frames = ShopFloorFrameFactory(shopFloor, geometry)

    private fun update(isRunning: Boolean = true) = sounds.update(frames.capture(), 0.1f, isRunning)

    @Test
    fun `steps follow the drawn walk, and a paused floor keeps only its room`() {
        update()
        cycles = 0.4f
        update()
        assertEquals(listOf("step"), played.map { it.first })
        cycles = 0.5f
        update()
        assertEquals(listOf("step", "step"), played.map { it.first })
        assertTrue("belts" in held)

        held.clear()
        cycles = 1f
        update(isRunning = false)
        assertEquals(2, played.size)
        assertEquals(listOf("room"), held)
    }

    @Test
    fun `an event sounds where it happened, and feedback in the middle`() {
        sounds.heard(ProductPlacedOnBeltEvent("p", "wheel", TileCoordinate(7, 10), byObjectId = null, levelId = null))
        sounds.heard(ProductPickedUpEvent("walker", null, "p", "wheel", TileCoordinate(5, 9), levelId = null))

        val dropAt = shopFloor.grid.worldXFor(TileCoordinate(7, 10))
        assertEquals(listOf("drop" to SoundPlace(1f, dropAt), "chime" to SoundPlace.CENTRE), played)
    }

    @Test
    fun `the ear hears a side, and less of what is far off the screen`() {
        val camera = CameraRig(CameraBounds.of(shopFloor.blueprint.camera, SHOP_PLAY_WINDOW))
        val ear = FloorEar(camera)
        val left = ear.placeOf(0f, 400f)
        val right = ear.placeOf(1500f, 400f)
        assertTrue(left.pan < -0.3f && right.pan > 0.3f, "$left $right")
        assertEquals(1f, right.gain)
        assertTrue(ear.placeOf(5000f, 400f).gain == 0f)

        camera.glideTo(CameraShot(800f, 450f, zoom = 0.5f))
        camera.update(0.1f)
        assertTrue(ear.placeOf(800f, 400f).gain < 0.8f)
    }
}
