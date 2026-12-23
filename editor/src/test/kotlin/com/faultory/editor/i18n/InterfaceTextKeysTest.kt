package com.faultory.editor.i18n

import com.faultory.core.i18n.UiMessageKey
import com.faultory.editor.EditorFixtures
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InterfaceTextKeysTest {
    @Test
    fun `shipped and fixture interface files hold no key the game does not have`() {
        val known = UiMessageKey.entries.map { it.path }.toSet()
        val shipped = EditorFixtures.shippedAssets()
        val fixtures = Paths.get(requireNotNull(javaClass.getResource("/assets")).toURI())
        for (root in listOf(shipped, fixtures)) {
            val files = uiFiles(root)
            assertTrue(files.isNotEmpty(), "no interface files under $root")
            for (file in files) {
                val keys = Json.parseToJsonElement(file.readText()).jsonObject.keys
                assertEquals(emptySet(), keys - known, "orphan keys in $file")
            }
        }
    }

    private fun uiFiles(assets: Path): List<Path> = assets.resolve("i18n/ui").listDirectoryEntries("*.json")
}
