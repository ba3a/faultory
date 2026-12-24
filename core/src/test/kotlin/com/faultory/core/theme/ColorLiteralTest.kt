package com.faultory.core.theme

import com.faultory.core.TestAssets
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A colour of the interface belongs to the theme, so no code that draws may spell one out. */
class ColorLiteralTest {
    @Test
    fun `no package that draws spells out a colour`() {
        val found = drawingSources().flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                "${file.name}:${index + 1}: ${line.trim()}".takeIf { isColorLiteral(line) }
            }
        }

        assertEquals(emptyList(), found)
    }

    @Test
    fun `the check knows the ways to write a colour`() {
        val literals = listOf(
            "val band = Color(0.1f, 0.2f, 0.3f, 1f)",
            "val band = Color(WALL)",
            "font.color = Color.RED",
            """val band = Color.valueOf("102030")""",
            "const val WALL: Int = 0x4A4F57FF",
            "val missing = 0xFF00FF",
            """val text = "#102030"""",
            "ScreenUtils.clear(0.06f, 0.07f, 0.09f, 1f)",
            "batch.setColor(1f, 0f, 0f, 1f)",
        )
        val neutral = listOf(
            "batch.color = Color.WHITE",
            "private val color = Color()",
            "Color.rgba8888ToColor(color, rgba)",
            "private const val GOLDEN_GAMMA = -0x61c8864680b583ebL",
        )

        literals.forEach { assertTrue(isColorLiteral(it), it) }
        neutral.forEach { assertTrue(!isColorLiteral(it), it) }
    }

    private fun isColorLiteral(line: String): Boolean =
        COMMENT_STARTS.none { line.trimStart().startsWith(it) } && LITERALS.any { it.containsMatchIn(line) }

    private fun drawingSources(): List<File> {
        val core = TestAssets.root.parent.resolve("core/src/main/kotlin/com/faultory/core").toFile()
        val packages = DRAWING_PACKAGES.flatMap { name ->
            val files = core.resolve(name).walk().filter { it.extension == "kt" }.toList()
            assertTrue(files.isNotEmpty(), "No sources in core.$name")
            files
        }
        val root = core.listFiles().orEmpty().filter { it.extension == "kt" }
        return (root + packages).filterNot { it.name == DEBUG_TOOL }
    }

    private companion object {
        /** `screens` covers its subpackages. */
        val DRAWING_PACKAGES = listOf("render", "capture", "graphics", "scenery", "factorymap", "screens")
        const val DEBUG_TOOL = "CaptureDebugLayer.kt"
        val COMMENT_STARTS = listOf("//", "/*", "*")

        val LITERALS = listOf(
            Regex("""\bColor\((?!\))"""),
            Regex("""\bColor\.(?!WHITE\b|rgba8888ToColor\b)\w"""),
            Regex("""\b0x(?:[0-9a-fA-F]{2}){3,4}\b"""),
            Regex(""""#(?:[0-9a-fA-F]{2}){3,4}""""),
            Regex("""(?:\bclear|\bglClearColor|\bsetColor|\bcolor\.set)\(\s*[0-9]"""),
        )
    }
}
