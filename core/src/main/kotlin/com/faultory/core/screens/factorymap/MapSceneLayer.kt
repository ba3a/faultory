package com.faultory.core.screens.factorymap

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Rectangle
import com.faultory.core.config.GameConfig
import com.faultory.core.factorymap.BeltCargo
import com.faultory.core.factorymap.FactoryMapScene
import com.faultory.core.factorymap.MapActorState
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.screens.worldview.ChromeVisibility
import com.faultory.core.screens.shopfloor.SpritePlacement
import com.faultory.core.screens.shopfloor.productFaultTint
import com.faultory.core.screens.shopfloor.productFill
import com.faultory.core.screens.worldview.RenderLayer

/** What moves and changes what [MapSceneLayer] draws. */
class MapSceneState(
    val scene: FactoryMapScene,
    val controller: FactoryMapController,
    val returnScene: ReturnScene
)

/**
 * The belts, then the cargo, actors, buildings and props, far to near, all through the sprite batch so
 * shapes and art sort together. Art replaces a shape wherever the skin has some. A locked building
 * draws in greyscale and does not animate, nor does a belt that is not running; the thing pointed at is
 * brightened.
 */
class MapSceneLayer(
    private val layout: MapLayout,
    beltTiles: List<MapBeltTile>,
    state: MapSceneState,
    private val visibility: ChromeVisibility,
    private val art: MapArt
) : RenderLayer<MapRenderContext> {
    private val scene = state.scene
    private val controller = state.controller
    private val returnScene = state.returnScene
    private val belts = beltTiles.map(::MapBeltArt)
    private val color = Color()
    private val cargoPlacement = SpritePlacement()
    private val actorBounds = Rectangle()

    /** While true every part adds the same light instead of its own colour. */
    private var isBrightening = false

    /** Scales the alpha of what is painted, to fade one look in over another. */
    private var opacity = 1f

    /** The context of the pass being drawn. */
    private lateinit var ctx: MapRenderContext

    override fun drawSprite(ctx: MapRenderContext) {
        this.ctx = ctx
        drawBelts()
        layout.forEachFarToNear(
            others = scene.movers,
            bottomOf = { (it.y - HALF) * TILE },
            onOther = {
                when (it) {
                    is BeltCargo -> drawCargo(ctx, it)
                    is MapActorState -> drawActor(ctx, it)
                }
            }
        ) { item ->
            when (item) {
                is MapDrawItem.Building -> drawBuilding(ctx, item)
                is MapDrawItem.Prop -> drawProp(ctx, item.box)
            }
        }
        ctx.spriteBatch.color = Color.WHITE
    }

    private fun drawBelts() {
        for (drawn in belts) {
            val x = drawn.belt.tile.x * TILE
            val y = drawn.belt.tile.y * TILE
            val region = art.belt(drawn, scene.isRunning(drawn.belt.beltId), ctx.delta)
            if (region != null) {
                // Belts are ground art, so a frame is stretched to cover its tile.
                tint(ctx, Color.WHITE)
                ctx.spriteBatch.draw(region, x, y, TILE, TILE)
            } else {
                fill(ctx.colors { map.belt }, x, y, TILE, TILE)
                fill(ctx.colors { map.beltEdge }, x + BELT_INSET, y + BELT_INSET, BELT_MARK, BELT_MARK)
            }
        }
    }

    /** Art with its fault mask, or tinted where there is none, as on the shop floor; else a square. */
    private fun drawCargo(ctx: MapRenderContext, cargo: BeltCargo) {
        val x = (cargo.x - HALF) * TILE
        val y = (cargo.y - HALF) * TILE
        val definition = art.product(cargo.productId)
        val region = definition?.let {
            ctx.frameLookup.region(it, cargo.animationId, SpriteAction.ON_BELT.id, cargo.heading, ctx.delta)
        }
        if (definition == null || region == null) {
            val size = TILE - 2 * CARGO_INSET
            fill(ctx.colors.productFill(cargo.faultReason), x + CARGO_INSET, y + CARGO_INSET, size, size)
            return
        }
        val mask = SpriteAction.faultOverlayFor(cargo.faultReason)?.let { overlay ->
            ctx.frameLookup.overlayRegion(
                definition,
                cargo.faultAnimationId,
                overlay.id,
                cargo.heading,
                ctx.delta
            )
        }
        val tint = if (mask == null) ctx.colors.productFaultTint(cargo.faultReason) else null
        drawStanding(ctx, region, x, y, tint ?: Color.WHITE)
        if (mask != null) drawStanding(ctx, mask, x, y, Color.WHITE)
    }

    private fun drawStanding(ctx: MapRenderContext, region: TextureRegion, x: Float, y: Float, own: Color) {
        cargoPlacement.setStandingOnTile(
            regionWidth = region.regionWidth.toFloat(),
            regionHeight = region.regionHeight.toFloat(),
            tileWorldX = x,
            tileWorldY = y,
            tileSize = TILE
        )
        tint(ctx, own)
        ctx.spriteBatch.draw(
            region,
            cargoPlacement.worldX,
            cargoPlacement.worldY,
            cargoPlacement.width,
            cargoPlacement.height
        )
    }

    /** Art spans the actor's width and keeps its shape; else a block of its colour. */
    private fun drawActor(ctx: MapRenderContext, actor: MapActorState) {
        val bounds = actor.worldBounds(actorBounds)
        val region = art.actor(actor, ctx.delta)
        if (region != null) {
            paintArt(ctx, region, bounds)
        } else {
            fill(fallbackColor(actor.colorRgba), bounds.x, bounds.y, bounds.width, bounds.height)
        }
    }

    private fun drawBuilding(ctx: MapRenderContext, item: MapDrawItem.Building) {
        val levelId = item.box.levelId
        val card = controller.levelCard(levelId)?.let(returnScene::shown)
        val unlocking = returnScene.unlockProgress(levelId)
        val isLocked = card?.isLocked == true
        val isHighlighted = isPointedAt(
            controller.selectedLevelId == levelId || (controller.hovered as? MapTarget.Level)?.levelId == levelId
        )
        val region = item.skin?.let {
            art.building(
                levelId,
                it,
                isLocked,
                isWorking = card?.isWorking == true,
                ctx.delta,
                if (unlocking != null) SpriteAction.UNLOCKING.id else scene.buildingAction(levelId)
            )
        }
        if (isLocked || unlocking != null) ctx.spriteBatch.shader = ctx.graphics.greyscale
        paintBuilding(ctx, item, region)
        if (unlocking != null) {
            // Colour fades in over the grey building.
            ctx.spriteBatch.shader = null
            opacity = unlocking
            paintBuilding(ctx, item, region)
            opacity = 1f
        }
        if (isHighlighted) brighten(ctx) { paintBuilding(ctx, item, region) }
        if (isLocked) ctx.spriteBatch.shader = null
    }

    private fun paintBuilding(ctx: MapRenderContext, item: MapDrawItem.Building, region: TextureRegion?) {
        val bounds = item.bounds
        when {
            region != null -> paintArt(ctx, region, bounds)
            item.box.isUnplaced -> fill(ctx.colors { map.unplaced }, bounds.x, bounds.y, bounds.width, bounds.height)
            else -> paintShape(item.box.levelId, bounds)
        }
    }

    /** A front wall below a roof: the shop floor's three-quarter view. */
    private fun paintShape(levelId: String, bounds: Rectangle) {
        val wallHeight = bounds.height * WALL_SHARE
        val roofHeight = bounds.height - wallHeight
        val roofs = ctx.colors.theme.map.roofs
        val roof = ctx.colors[roofs[Math.floorMod(levelId.hashCode(), roofs.size)]]
        fill(ctx.colors { map.wall }, bounds.x, bounds.y, bounds.width, wallHeight)
        fill(roof, bounds.x, bounds.y + wallHeight, bounds.width, roofHeight)
        fill(ctx.colors { map.ridge }, bounds.x, bounds.y + wallHeight + roofHeight / 2f, bounds.width, RIDGE)
        val doorWidth = bounds.width * DOOR_SHARE
        val doorX = bounds.x + (bounds.width - doorWidth) / 2f
        fill(ctx.colors { map.door }, doorX, bounds.y, doorWidth, wallHeight * DOOR_HEIGHT_SHARE)
        val windowSize = wallHeight * WINDOW_SHARE
        val windowY = bounds.y + (wallHeight - windowSize) / 2f
        fill(ctx.colors { map.window }, bounds.x + windowSize, windowY, windowSize, windowSize)
        fill(ctx.colors { map.window }, bounds.x + bounds.width - 2 * windowSize, windowY, windowSize, windowSize)
    }

    private fun drawProp(ctx: MapRenderContext, prop: MapPropBox) {
        if (!scene.isPropVisible(prop.propId)) return
        val region = art.prop(prop.propId, prop.skin, ctx.delta, scene.propAction(prop.propId))
        fun paint() {
            if (region != null) {
                paintArt(ctx, region, prop.bounds)
            } else {
                fill(fallbackColor(prop.colorRgba), prop.bounds.x, prop.bounds.y, prop.bounds.width, prop.bounds.height)
            }
        }
        paint()
        if (isPointedAt((controller.hovered as? MapTarget.Prop)?.propId == prop.propId)) brighten(ctx, ::paint)
    }

    /** Brightening is a hover highlight, so it hides with the outline. */
    private fun isPointedAt(isTarget: Boolean): Boolean =
        isTarget && visibility.isVisible(ChromeElement.HOVER_HIGHLIGHTS)

    /** Art spans the footprint's width and keeps its shape, so height overhangs away from the viewer. */
    private fun paintArt(ctx: MapRenderContext, region: TextureRegion, bounds: Rectangle) {
        tint(ctx, Color.WHITE)
        val height = bounds.width * region.regionHeight / region.regionWidth
        ctx.spriteBatch.draw(region, bounds.x, bounds.y, bounds.width, height)
    }

    /** An authored colour, or the theme's for one that is none. */
    private fun fallbackColor(rgba: Int?): Color {
        if (rgba == null) return ctx.colors { map.missingColor }
        Color.rgba8888ToColor(color, rgba)
        return color
    }

    /** Repeats [paint] as added light, which brightens art and shapes alike. */
    private inline fun brighten(ctx: MapRenderContext, paint: () -> Unit) {
        val batch = ctx.spriteBatch
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
        isBrightening = true
        paint()
        isBrightening = false
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
    }

    private fun tint(ctx: MapRenderContext, own: Color) {
        val shown = if (isBrightening) ctx.colors { map.brighten } else own
        ctx.spriteBatch.setColor(shown.r, shown.g, shown.b, shown.a * opacity)
    }

    private fun fill(own: Color, x: Float, y: Float, width: Float, height: Float) {
        tint(ctx, own)
        ctx.spriteBatch.draw(ctx.graphics.pixel, x, y, width, height)
    }

    private companion object {
        const val TILE = GameConfig.tileSize
        const val HALF = 0.5f
        const val CARGO_INSET = 12f
        const val BELT_INSET = TILE * 0.35f
        const val BELT_MARK = TILE * 0.3f
        const val WALL_SHARE = 0.4f
        const val DOOR_SHARE = 0.18f
        const val DOOR_HEIGHT_SHARE = 0.75f
        const val WINDOW_SHARE = 0.4f
        const val RIDGE = 6f
    }
}
