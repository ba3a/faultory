package com.faultory.core.screens.factorymap

import com.faultory.core.config.GameConfig
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.factorymap.FactoryMapScene
import com.faultory.core.factorymap.MapActor
import com.faultory.core.factorymap.MapActorKind
import com.faultory.core.factorymap.MapRoute
import com.faultory.core.factorymap.MapSize
import com.faultory.core.factorymap.Rate
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.shop.TileCoordinate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MapActorBoundsTest {
    private val tile = GameConfig.tileSize

    private fun sceneWith(textId: String?): FactoryMapScene {
        val map = FIXTURE_MAP.copy(
            actors = listOf(MapActor("person", MapActorKind.PERSON, "skin", 1f, MapSize(2f, 3f), "#808080")),
            routes = listOf(
                MapRoute(
                    "walk",
                    listOf(TileCoordinate(4, 5), TileCoordinate(20, 5)),
                    listOf("person"),
                    Rate(base = 600f),
                    maxActors = 1,
                    textId = textId
                )
            )
        )
        val scene = FactoryMapScene(
            map,
            emptyList(),
            { EvaluationContext(InMemorySaveRepository(), EncounterProgress(), ConditionLibrary()) }
        )
        scene.update(1f)
        return scene
    }

    @Test
    fun `an actor is centred on its tile and stands on the tile's lower edge`() {
        val bounds = sceneWith("plea").actors.single().worldBounds()

        assertEquals(3.5f * tile, bounds.x)
        assertEquals(5f * tile, bounds.y)
        assertEquals(2f * tile, bounds.width)
        assertEquals(3f * tile, bounds.height)
    }

    @Test
    fun `only an actor with a text is picked, and only where it shows`() {
        val scene = sceneWith("plea")

        assertEquals("plea", plotActorAt(scene.actors, 4.5f * tile, 7f * tile)?.textId)
        assertNull(plotActorAt(scene.actors, 4.5f * tile, 9f * tile))
        assertNull(plotActorAt(sceneWith(null).actors, 4.5f * tile, 7f * tile))
    }
}
