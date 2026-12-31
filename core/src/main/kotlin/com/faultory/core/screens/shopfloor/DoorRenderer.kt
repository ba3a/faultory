package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.shop.ShopDoor
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.plus

/**
 * The doors of the shop, as shapes. The leaf stands in the wall, which the camera at rest does not
 * show, so a sill marks the door on its floor tile too.
 */
class DoorRenderer(private val shopFloor: ShopFloor) : ShopFloorLayer {
    private val areas = shopFloor.grid.doors.flatMap { listOf(leafOf(it), sillOf(it)) }

    override fun drawFill(ctx: ShopFloorRenderContext) {
        ctx.shapeRenderer.color = ctx.colors { floor.door }
        areas.forEach { ctx.shapeRenderer.rect(it.x, it.y, it.width, it.height) }
    }

    override fun drawLine(ctx: ShopFloorRenderContext) {
        ctx.shapeRenderer.color = ctx.colors { floor.doorFrame }
        areas.forEach { ctx.shapeRenderer.rect(it.x, it.y, it.width, it.height) }
    }

    private fun leafOf(door: ShopDoor): Rectangle {
        val cell = door.tile + door.side.step()
        val size = GameConfig.tileSize
        return Rectangle(shopFloor.grid.worldXFor(cell), shopFloor.grid.worldYFor(cell), size, size)
    }

    /** A strip of the door's tile along its [ShopDoor.side]. */
    private fun sillOf(door: ShopDoor): Rectangle {
        val size = GameConfig.tileSize
        val step = door.side.step()
        return Rectangle(
            shopFloor.grid.worldXFor(door.tile) + if (step.x > 0) size - SILL_DEPTH else 0f,
            shopFloor.grid.worldYFor(door.tile) + if (step.y > 0) size - SILL_DEPTH else 0f,
            if (step.x != 0) SILL_DEPTH else size,
            if (step.y != 0) SILL_DEPTH else size
        )
    }

    private companion object {
        const val SILL_DEPTH = 10f
    }
}

/** A light that swells on the tile of each door that a wave is about to come through. */
class DoorLightRenderer(private val shopFloor: ShopFloor, private val notices: WaveNotices) : ShopFloorLayer {
    private val shade = Color()
    private var seconds = 0f

    override fun prepare(ctx: ShopFloorRenderContext) {
        seconds = (seconds + ctx.delta) % PULSE_SECONDS
    }

    override fun drawFill(ctx: ShopFloorRenderContext) {
        val lit = notices.litDoorIds()
        if (lit.isEmpty()) return
        val wave = (1f - MathUtils.cos(seconds / PULSE_SECONDS * MathUtils.PI2)) / 2f
        shade.set(ctx.colors { floor.doorLight })
        shade.a *= DIMMEST + (1f - DIMMEST) * wave
        ctx.shapeRenderer.color = shade
        for (door in shopFloor.grid.doors) {
            if (door.id !in lit) continue
            val size = GameConfig.tileSize
            ctx.shapeRenderer.rect(shopFloor.grid.worldXFor(door.tile), shopFloor.grid.worldYFor(door.tile), size, size)
        }
    }

    private companion object {
        const val PULSE_SECONDS = 1.2f

        /** The least share of the light's strength. */
        const val DIMMEST = 0.35f
    }
}
