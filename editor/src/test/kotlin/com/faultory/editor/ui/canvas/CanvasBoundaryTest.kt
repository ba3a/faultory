package com.faultory.editor.ui.canvas

import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The shared canvas code serves the shop canvas too, so it must not know the factory map. */
class CanvasBoundaryTest {
    private val mapOnly = listOf(
        "com.faultory.core.factorymap",
        "com.faultory.core.screens.factorymap",
        "com.faultory.editor.ui.map",
        "FactoryMap",
        "factoryMap",
        "MapTool",
        "MapHit",
        "MapElement",
    )

    @Test
    fun `shared canvas code has no reference to the factory map`() {
        val sources = Path.of("src/main/kotlin/com/faultory/editor/ui/canvas")
            .listDirectoryEntries()
            .filter { it.extension == "kt" }
        assertTrue(sources.isNotEmpty(), "no canvas sources found")

        val references = sources.flatMap { source ->
            val text = source.readText()
            mapOnly.filter { it in text }.map { "${source.name}: $it" }
        }

        assertEquals(emptyList(), references)
    }
}
