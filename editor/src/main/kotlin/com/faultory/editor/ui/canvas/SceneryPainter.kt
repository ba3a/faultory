package com.faultory.editor.ui.canvas

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.utils.Disposable
import com.faultory.core.config.GameConfig
import com.faultory.core.graphics.SkinFrameResolver
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.scenery.SceneryContent
import com.faultory.core.scenery.SceneryLayout
import com.faultory.core.scenery.WallFallback
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.TileRect
import com.faultory.core.theme.themeRgba
import com.faultory.editor.graphics.SkinStateService
import com.faultory.editor.ui.inspector.WhitePixel
import java.nio.file.Files
import java.nio.file.Path

/**
 * Draws tile-space pictures for the editor's previews: a [SceneryLayout] with whatever art is baked,
 * and the flat fills and outlines on top. Set [frame] before drawing.
 */
class SceneryPainter(private val assetsRoot: Path) : Disposable {
    private val skins = SkinStateService(assetsRoot)
    private val atlases = mutableMapOf<String, TextureAtlas?>()
    private val regionsBySkin = mutableMapOf<String, TextureRegion?>()
    private val tint = Color()

    private lateinit var batch: Batch
    private lateinit var projection: TileProjection
    private var left = 0f
    private var bottom = 0f

    /** Draws into [batch], with [projection]'s origin at ([left], [bottom]). */
    fun frame(batch: Batch, projection: TileProjection, left: Float, bottom: Float) {
        this.batch = batch
        this.projection = projection
        this.left = left
        this.bottom = bottom
    }

    /** Terrain colours over [cells], then the ground tiles, then the walls. */
    fun scenery(layout: SceneryLayout, content: SceneryContent, cells: TileRect) {
        drawTerrain(layout, cells)
        drawGroundTiles(layout, content)
        drawWalls(layout, content)
    }

    /** Forgets the art looked up so far, so a changed skin shows. */
    fun forgetArt() {
        regionsBySkin.clear()
    }

    fun fill(tileX: Float, tileY: Float, tilesWide: Float, tilesHigh: Float, color: Color) {
        batch.color = color
        val width = tilesWide * projection.pixelsPerTile
        val height = tilesHigh * projection.pixelsPerTile
        batch.draw(WhitePixel.region, left + projection.x(tileX), bottom + projection.y(tileY), width, height)
    }

    fun outline(rect: TileRect, color: Color, thickness: Float = LINE) {
        batch.color = color
        val x = left + projection.x(rect.x.toFloat())
        val y = bottom + projection.y(rect.y.toFloat())
        val right = left + projection.x((rect.maxX + 1).toFloat())
        val top = bottom + projection.y((rect.maxY + 1).toFloat())
        batch.draw(WhitePixel.region, x, y, right - x, thickness)
        batch.draw(WhitePixel.region, x, top - thickness, right - x, thickness)
        batch.draw(WhitePixel.region, x, y, thickness, top - y)
        batch.draw(WhitePixel.region, right - thickness, y, thickness, top - y)
    }

    private fun drawTerrain(layout: SceneryLayout, cells: TileRect) {
        for (cy in cells.yRange) {
            for (cx in cells.xRange) {
                val terrain = layout.terrainAt(cx, cy)
                if (terrain == SceneryLayout.NONE) continue
                Color.rgba8888ToColor(tint, layout.terrainColors[terrain])
                fill(cx.toFloat(), cy.toFloat(), 1f, 1f, tint)
            }
        }
    }

    private fun drawGroundTiles(layout: SceneryLayout, content: SceneryContent) {
        batch.setColor(1f, 1f, 1f, 1f)
        val ground = layout.ground
        val tiles = content.tiles.tiles
        val size = projection.pixelsPerTile
        for (tileIndex in ground.usedTileIndices) {
            val region = regionFor(tiles[tileIndex].skin) ?: continue
            for (packed in ground.tileVertices[tileIndex]) {
                val x = left + projection.x(ground.vertexX(packed) - HALF_TILE)
                val y = bottom + projection.y(ground.vertexY(packed) - HALF_TILE)
                batch.draw(region, x, y, size, size)
            }
        }
    }

    private fun drawWalls(layout: SceneryLayout, content: SceneryContent) {
        val walls = content.walls.walls
        val wallColor = themeRgba(content.colors.wall)
        for (cell in layout.walls) {
            val region = walls.getOrNull(cell.pieceIndex)?.let { regionFor(it.skin) }
            if (region == null) {
                if (cell.fallback == WallFallback.COLOR) {
                    Color.rgba8888ToColor(tint, wallColor)
                    fill(cell.x.toFloat(), cell.y.toFloat(), 1f, 1f, tint)
                }
                continue
            }
            // Same anchoring as the game's WallRenderer, in tiles: flush with the floor-facing edge.
            val artWidth = region.regionWidth / GameConfig.tileSize
            val artHeight = region.regionHeight / GameConfig.tileSize
            val x = anchored(cell.x.toFloat(), artWidth, cell.segment.towardFloorX)
            val y = anchored(cell.y.toFloat(), artHeight, cell.segment.towardFloorY)
            batch.setColor(1f, 1f, 1f, 1f)
            batch.draw(
                region,
                left + projection.x(x),
                bottom + projection.y(y),
                artWidth * projection.pixelsPerTile,
                artHeight * projection.pixelsPerTile
            )
        }
    }

    private fun anchored(cellStart: Float, size: Float, towardFloor: Int): Float = when {
        towardFloor > 0 -> cellStart + 1f - size
        towardFloor < 0 -> cellStart
        else -> cellStart + (1f - size) / 2f
    }

    /** The first `idle` south-facing frame of [skinId] from its baked atlas. */
    private fun regionFor(skinId: String): TextureRegion? = regionsBySkin.getOrPut(skinId) {
        val skin = skins.load(skinId) ?: return@getOrPut null
        val resolution = SkinFrameResolver.resolve(skin, SpriteAction.IDLE.id, Orientation.SOUTH)
            ?: return@getOrPut null
        val frame = resolution.clip.frames[resolution.orientation]?.firstOrNull() ?: return@getOrPut null
        atlasAt(skin.atlas)?.findRegion(frame)
    }

    private fun atlasAt(relativePath: String): TextureAtlas? = atlases.getOrPut(relativePath) {
        val path = assetsRoot.resolve(relativePath)
        if (relativePath.isBlank() || !Files.isRegularFile(path)) return@getOrPut null
        runCatching { TextureAtlas(FileHandle(path.toFile())) }.getOrNull()
    }

    override fun dispose() {
        atlases.values.forEach { it?.dispose() }
        atlases.clear()
        regionsBySkin.clear()
    }

    private companion object {
        const val HALF_TILE = 0.5f
        const val LINE = 1f
    }
}
