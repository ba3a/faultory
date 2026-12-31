package com.faultory.core.screens.factorymap

import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.Viewport
import com.faultory.core.controls.KeyBindings
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapBuilding
import com.faultory.core.factorymap.MapProp
import com.faultory.core.factorymap.MapSize
import com.faultory.core.save.InMemoryPlayerPreferencesRepository
import com.faultory.core.screens.worldview.AllVisible
import com.faultory.core.screens.worldview.CameraBounds
import com.faultory.core.screens.worldview.CameraRig
import com.faultory.core.screens.worldview.ChromeVisibility
import com.faultory.core.screens.worldview.PlayWindow
import com.faultory.core.screens.worldview.PointerState
import com.faultory.core.shop.CameraFraming
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect

internal val GROUNDS = TileRect(0, 0, 60, 34)

/** Buildings for every level but `unplaced`, and one prop with a text. */
internal val FIXTURE_MAP = FactoryMap(
    grounds = GROUNDS,
    camera = CameraFraming(rest = GROUNDS, limit = GROUNDS.expandedBy(8)),
    buildings = listOf("a" to 4, "locked" to 18, "finished" to 32, "started" to 46).map { (id, x) ->
        MapBuilding("$id-building", id, TileRect(x, 14, 9, 7), "skin_$id")
    },
    props = listOf(MapProp("notice", TileCoordinate(30, 26), MapSize(2f, 2f), "p", "#808080", textId = "notice-text"))
)

internal val LEVEL_IDS = listOf("a", "locked", "finished", "started", "unplaced")

internal fun card(
    levelId: String,
    isLocked: Boolean = false,
    hasUnfinishedShift: Boolean = false,
    isShiftFinished: Boolean = false
) = LevelCard(levelId, isLocked, false, 0, null, hasUnfinishedShift, isShiftFinished, isWorking = false)

internal val CARDS = listOf(
    card("a"),
    card("locked", isLocked = true),
    card("finished", isShiftFinished = true),
    card("started", hasUnfinishedShift = true),
    card("unplaced")
).associateBy { it.levelId }

/** The map's logic wired as the screen wires it, with a camera and a viewport that needs no GL. */
internal class MapHarness(visibility: ChromeVisibility = AllVisible) {
    val keys = KeyBindings(InMemoryPlayerPreferencesRepository())
    val opened = mutableListOf<String>()
    val clicked = mutableListOf<MapTarget>()
    val restarted = mutableListOf<String>()
    val layout = MapLayout.of(FIXTURE_MAP, LEVEL_IDS)
    val camera = CameraRig(CameraBounds.of(FIXTURE_MAP.camera, PlayWindow(0f, 1600f, 0f, 900f)))
    private val uiViewport = object : Viewport() {
        override fun unproject(touchCoords: Vector3): Vector3 = touchCoords
    }
    private val worldViewport = object : Viewport() {
        override fun unproject(touchCoords: Vector3): Vector3 {
            val rig = this@MapHarness.camera
            val x = rig.renderCenterX() + (touchCoords.x - 800f) / rig.zoom
            val y = rig.renderCenterY() + (touchCoords.y - 450f) / rig.zoom
            return touchCoords.set(x, y, 0f)
        }
    }
    val pointer = PointerState(uiViewport, worldViewport, camera.bounds)
    var menuOpened = 0
    val returnScene = ReturnScene(timing = FIXTURE_MAP.returnScene, stage = object : ReturnStage {
        override fun moveCameraTo(levelId: String, seconds: Float) = Unit

        override fun holdBelts(beltIds: Set<String>) = Unit
    })

    val controller: FactoryMapController = FactoryMapController(
        layout = layout,
        cards = CARDS,
        propTextIds = mapOf("notice" to "notice-text"),
        focusLevelId = "a",
        visibility = visibility,
        keys = keys,
        actions = object : MapActions {
            override fun openLevel(levelId: String) {
                opened += levelId
            }

            override fun restartLevel(levelId: String) {
                restarted += levelId
            }

            override fun followLevel(levelId: String) = hud.follow(levelId)

            override fun clicked(target: MapTarget) {
                clicked += target
            }

            override fun cardOpened() {
                val clicked = input.isClicking
                hud.cardOpened(pointer.uiX.takeIf { clicked }, pointer.uiY.takeIf { clicked })
            }
        }
    )
    val hud: MapHud = MapHud(
        controller,
        layout,
        camera,
        visibility,
        cardText = { CardText("Title", body = "Body", playLabel = "Play", restartLabel = "Restart") },
        textHeight = { _, _ -> 40f }
    )
    val input: FactoryMapInput =
        FactoryMapInput(controller, layout, hud, pointer, returnScene = returnScene) { menuOpened++ }

    fun frames(count: Int = 1) = repeat(count) {
        controller.update(FRAME)
        camera.update(FRAME)
        hud.update()
    }

    /** Where the middle of [levelId]'s building shows; the viewport's screen is the virtual one. */
    fun screenOf(levelId: String): Pair<Int, Int> {
        val shown = hud.uiBounds(requireNotNull(layout.building(levelId)).bounds)
        return shown.centerX().toInt() to shown.centerY().toInt()
    }

    fun click(x: Int, y: Int) {
        input.touchDown(x, y, 0, 0)
        frames()
    }

    companion object {
        const val FRAME = 1f / 60f
    }
}
