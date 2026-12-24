package com.faultory.core.graphics

import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.faultory.core.config.DebugFlags
import com.faultory.core.shop.Orientation

/** A frame of interface art, its size in pixels, and the action it was authored for. */
class ArtFrame(val region: TextureRegion, val width: Int, val height: Int, val action: String)

/** The frame of a skin that shows [action] after [elapsed] seconds, or null when the skin has none. */
fun interface ArtSource {
    fun frame(skinId: String, action: String, elapsed: Float): ArtFrame?
}

/** Art from loaded skins. A skin that gives none is reported once. */
class SkinArtSource(
    private val definitionLookup: (String) -> SkinDefinition?,
    private val atlasLookup: (String) -> TextureAtlas?,
    private val report: (skinId: String) -> Unit
) : ArtSource {
    private val clock = AnimationPlayer()
    private val reported = HashSet<String>()

    override fun frame(skinId: String, action: String, elapsed: Float): ArtFrame? {
        if (DebugFlags.forceShapeRendering) return null
        val found = find(skinId, action, elapsed)
        if (found == null && reported.add(skinId)) report(skinId)
        return found
    }

    private fun find(skinId: String, action: String, elapsed: Float): ArtFrame? {
        val definition = definitionLookup(skinId) ?: return null
        val resolution = SkinFrameResolver.resolve(definition, action, Orientation.SOUTH) ?: return null
        val index = clock.frameIndexFor(resolution.clip, resolution.orientation, elapsed) ?: return null
        val name = resolution.clip.frames[resolution.orientation]?.getOrNull(index) ?: return null
        val region = atlasLookup(definition.atlas)?.findRegion(name) ?: return null
        return ArtFrame(region, region.regionWidth, region.regionHeight, resolution.action)
    }
}
