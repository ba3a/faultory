package com.faultory.editor.ui.tree

import com.faultory.core.content.LevelCatalog
import com.faultory.core.content.SceneryStyleCatalog
import com.faultory.core.content.ShopCatalog
import com.faultory.core.content.TerrainCatalog
import com.faultory.core.content.TileCatalog
import com.faultory.core.content.WallCatalog
import com.faultory.core.graphics.InteractionCatalog
import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.CatalogCollection
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.repository.AssetRepository
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Every catalog group in the asset tree must offer a way to add an entry, even when it is empty. */
class CatalogRowsTest {
    private lateinit var tempRoot: Path
    private lateinit var document: EditorDocument

    @BeforeTest
    fun setUp() {
        tempRoot = EditorFixtures.copyToTempDir("catalog-rows-")
        document = AssetRepository(tempRoot).load()
    }

    @AfterTest
    fun tearDown() {
        EditorFixtures.projectOf(tempRoot).toFile().deleteRecursively()
    }

    @Test
    fun `an empty catalog still offers a create row`() {
        val empty = ShopCatalog(workers = emptyList(), machines = emptyList(), products = emptyList())
        document = document.copy(shopCatalog = empty, levelCatalog = LevelCatalog(emptyList()))
        document = document.copy(terrainCatalog = TerrainCatalog())
        document = document.copy(tileCatalog = TileCatalog())
        document = document.copy(wallCatalog = WallCatalog())
        document = document.copy(sceneryStyleCatalog = SceneryStyleCatalog())
        document = document.copy(interactionCatalog = InteractionCatalog())

        CatalogCollection.creatable.forEach { collection ->
            assertEquals(
                listOf<CatalogRow>(CatalogRow.Create(collection)),
                TreeNodeFactories.catalogRows(document, collection),
                collection.label,
            )
        }
    }

    @Test
    fun `a filled catalog lists its entries by id, then the create row`() {
        CatalogCollection.creatable.forEach { collection ->
            val expected = collection.ids(document).sorted()
                .map { CatalogRow.Entry(it, collection.selectionOf(it)) } + CatalogRow.Create(collection)
            assertEquals(expected, TreeNodeFactories.catalogRows(document, collection), collection.label)
        }
    }
}
