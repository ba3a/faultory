package com.faultory.editor.ui.tree

import com.faultory.core.content.SceneryStyleCatalog
import com.faultory.core.content.ShopCatalog
import com.faultory.core.content.TerrainCatalog
import com.faultory.core.content.TileCatalog
import com.faultory.core.content.WallCatalog
import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.CatalogCollection
import com.faultory.editor.repository.AssetRepository
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Every catalog group in the asset tree must offer a way to add an entry, even when it is empty. */
class CatalogRowsTest {
    private lateinit var tempRoot: Path
    private lateinit var repository: AssetRepository

    @BeforeTest
    fun setUp() {
        tempRoot = EditorFixtures.copyToTempDir("catalog-rows-")
        repository = AssetRepository(tempRoot)
    }

    @AfterTest
    fun tearDown() {
        EditorFixtures.projectOf(tempRoot).toFile().deleteRecursively()
    }

    @Test
    fun `an empty catalog still offers a create row`() {
        repository.shopCatalog = ShopCatalog(workers = emptyList(), machines = emptyList(), products = emptyList())
        repository.terrainCatalog = TerrainCatalog()
        repository.tileCatalog = TileCatalog()
        repository.wallCatalog = WallCatalog()
        repository.sceneryStyleCatalog = SceneryStyleCatalog()

        CatalogCollection.creatable.forEach { collection ->
            assertEquals(
                listOf<CatalogRow>(CatalogRow.Create(collection)),
                TreeNodeFactories.catalogRows(repository, collection),
                collection.label,
            )
        }
    }

    @Test
    fun `a filled catalog lists its entries by id, then the create row`() {
        CatalogCollection.creatable.forEach { collection ->
            val expected = collection.ids(repository).sorted()
                .map { CatalogRow.Entry(it, collection.selectionOf(it)) } + CatalogRow.Create(collection)
            assertEquals(expected, TreeNodeFactories.catalogRows(repository, collection), collection.label)
        }
    }
}
