package com.faultory.core.render

import com.faultory.core.TestAssets
import kotlin.test.Test
import kotlin.test.assertEquals

/** A plain `ShapeRenderer` after a sprite batch draws translucent colours opaque. */
class BlendedShapeRendererTest {
    @Test
    fun `only the blended shape renderer is a shape renderer`() {
        val sources = TestAssets.root.parent.resolve("core/src/main/kotlin").toFile()
        val makers = sources.walk()
            .filter { it.extension == "kt" && PLAIN_RENDERER.containsMatchIn(it.readText()) }
            .map { it.name }
            .toList()

        assertEquals(listOf("BlendedShapeRenderer.kt"), makers)
    }

    @Test
    fun `it turns blending on when a pass begins`() {
        val source = TestAssets.root.parent
            .resolve("core/src/main/kotlin/com/faultory/core/render/BlendedShapeRenderer.kt").toFile().readText()
        val begin = source.substringAfter("override fun begin(").substringBefore("super.begin(")

        assertEquals(true, "glEnable(GL20.GL_BLEND)" in begin)
    }

    private companion object {
        val PLAIN_RENDERER = Regex("""\bShapeRenderer\(""")
    }
}
