package com.faultory.editor.validation

import com.faultory.editor.model.MapElementKind
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.exists
import kotlin.test.Test
import kotlin.test.assertEquals

/** The shipped map, plot and conditions open in the editor without an error. */
class ShippedFactoryMapValidationTest {
    private val root: Path = generateSequence(Paths.get("").toAbsolutePath()) { it.parent }
        .map { it.resolve("assets") }
        .first { it.resolve("content/factory-map.json").exists() }
    private val document = AssetRepository(root).load()

    @Test
    fun `the shipped map passes validation`() {
        val elements = MapElementKind.entries.flatMap { kind ->
            kind.collection.ids(document).map { AssetSelection.MapElement(kind, it) }
        }
        val plot = document.encounterCatalog.encounters.map { AssetSelection.Encounter(it.id) }
        val selections = listOf(AssetSelection.MapRoot) + elements + plot

        val errors = selections.flatMap { selection ->
            ValidatorRegistry.validate(selection, ValidationContext(document, root, selection))
        }.filter { it.severity == Severity.ERROR }

        assertEquals(emptyList(), errors)
    }
}
