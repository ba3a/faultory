package com.faultory.core.screens.factorymap

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.factorymap.MapActorState

private const val HALF_TILE = 0.5f

/** Where an actor shows, in world units: centred on its tile, standing on the tile's lower edge. */
fun MapActorState.worldBounds(into: Rectangle = Rectangle()): Rectangle = into.set(
    (x - actor.size.width / 2f) * GameConfig.tileSize,
    (y - HALF_TILE) * GameConfig.tileSize,
    actor.size.width * GameConfig.tileSize,
    actor.size.height * GameConfig.tileSize
)

/** The nearest actor with a text under world point ([x], [y]). */
fun plotActorAt(actors: List<MapActorState>, x: Float, y: Float): MapTarget.Actor? {
    for (index in actors.indices.reversed()) {
        val state = actors[index]
        val textId = state.textId ?: continue
        val bounds = state.worldBounds()
        if (bounds.contains(x, y)) return MapTarget.Actor(state.actor.id, textId, bounds)
    }
    return null
}
