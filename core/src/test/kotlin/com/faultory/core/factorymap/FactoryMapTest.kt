package com.faultory.core.factorymap

import com.badlogic.gdx.assets.AssetManager
import com.badlogic.gdx.assets.loaders.resolvers.AbsoluteFileHandleResolver
import com.badlogic.gdx.files.FileHandle
import com.faultory.core.TestAssets
import com.faultory.core.assets.AssetPaths
import com.faultory.core.config.FaultoryJson
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.encounters.Condition
import com.faultory.core.shop.CameraFraming
import com.faultory.core.shop.ScenerySpec
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FactoryMapTest {
    @Test
    fun `a map with every element round-trips through json`() {
        val area = TileRect(0, 0, 10, 10)
        val size = MapSize(1f, 1.5f)
        val rate = Rate(base = 1f, perUnit = 0.5f, metric = FactoryMetric.WORKERS, max = 6f)
        val stage = Stage(
            condition = Condition.LevelCompleted("a"),
            visible = false,
            action = "protest",
            rate = rate,
            actorIds = listOf("p")
        )
        val map = FactoryMap(
            grounds = area,
            camera = CameraFraming(rest = area, limit = area.expandedBy(2)),
            scenery = ScenerySpec(floorTerrain = "yard"),
            seed = 7,
            buildings = listOf(MapBuilding("b", "a", area, "skin", listOf(stage))),
            belts = listOf(MapBelt("belt", "a", "c", listOf(TileCoordinate(1, 1), TileCoordinate(2, 1)), "s")),
            actors = listOf(MapActor("p", MapActorKind.PERSON, "skin", 2f, size, "#ff0000")),
            routes = listOf(
                MapRoute(
                    id = "r",
                    path = listOf(TileCoordinate(0, 0), TileCoordinate(5, 0)),
                    actorIds = listOf("p"),
                    rate = rate,
                    maxActors = 3,
                    stops = listOf(RouteStop(1, 2f, "load", "m", "loader")),
                    stages = listOf(stage),
                    loopFromIndex = 0,
                    textId = "t"
                )
            ),
            meetings = listOf(MapMeeting("m", listOf(MeetingRole("loader", "load")), 3f, 9f)),
            props = listOf(MapProp("tree", TileCoordinate(3, 3), size, "skin", "#00ff00", "t", listOf(stage)))
        )

        val json = FaultoryJson.instance.encodeToString(FactoryMap.serializer(), map)

        assertEquals(map, FaultoryJson.instance.decodeFromString(FactoryMap.serializer(), json))
    }

    @Test
    fun `the shipped map loads through its asset loader`() {
        val file = TestAssets.root.resolve(AssetPaths.factoryMap)
        val path = file.toAbsolutePath().toString()
        val loader = FactoryMapAssetLoader(AbsoluteFileHandleResolver())
        val assetManager = AssetManager()
        try {
            loader.loadAsync(assetManager, path, FileHandle(file.toFile()), null)
            val map = loader.loadSync(assetManager, path, FileHandle(file.toFile()), null)

            val levels = FileSystemContentSource(TestAssets.root).load().levelCatalog.levels
            assertEquals(levels.map { it.id }, map.buildings.sortedBy { it.area.x }.map { it.levelId })
            assertEquals(
                levels.flatMap { level -> level.supplyingLevelIds.map { it to level.id } },
                map.belts.map { it.fromLevelId to it.toLevelId }
            )
            assertTrue(map.buildings.all { map.grounds.encloses(it.area) })
            assertTrue(map.camera.limit.encloses(map.camera.rest))
        } finally {
            assetManager.dispose()
        }
    }
}
