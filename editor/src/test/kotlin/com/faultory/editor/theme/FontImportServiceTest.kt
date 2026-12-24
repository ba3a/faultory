package com.faultory.editor.theme

import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FontImportServiceTest {
    private val project: Path = createTempDirectory("font-import-")
    private val assets = project.resolve("assets").createDirectories()
    private val downloads = project.resolve("downloads").createDirectories()
    private val service = FontImportService(assets)

    @AfterTest
    fun tearDown() {
        project.toFile().deleteRecursively()
    }

    private fun source(name: String, content: String): Path =
        downloads.resolve(name).also { it.writeText(content) }

    @Test
    fun `an import copies the file and returns the path the theme names it by`() {
        val source = source("new.otf", "one")
        assertFalse(service.replaces(source))

        assertEquals("fonts/new.otf", service.copy(source))

        assertEquals("one", assets.resolve("fonts/new.otf").readText())
    }

    @Test
    fun `an import over another file is told, and one of the file onto itself is not`() {
        service.copy(source("ui.ttf", "one"))

        assertTrue(service.replaces(source("ui.ttf", "two")))
        assertFalse(service.replaces(assets.resolve("fonts/ui.ttf")))
    }

    @Test
    fun `a file that is not a font is refused`() {
        assertFailsWith<IllegalArgumentException> { service.copy(source("ui.png", "one")) }
    }
}
