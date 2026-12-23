package com.faultory.editor.model

import com.faultory.core.content.ShopCatalog
import com.faultory.editor.EditorFixtures
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.validation.Severity
import com.faultory.editor.validation.ValidationContext
import com.faultory.editor.validation.ValidatorRegistry
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Creating from scratch works for every catalog the editor offers, and starts from a valid entry. */
class CatalogCreationTest {
    private lateinit var tempRoot: Path
    private lateinit var repository: AssetRepository
    private lateinit var session: EditorSession
    private var document: EditorDocument
        get() = session.document
        set(value) {
            session.edit { value }
        }

    @BeforeTest
    fun setUp() {
        tempRoot = EditorFixtures.copyToTempDir("catalog-creation-")
        repository = AssetRepository(tempRoot)
        session = EditorSession(repository)
        // A belt is only valid on a supply link.
        val first = document.levelCatalog.levels.single()
        val second = first.copy(id = "spring-shop", supplyingLevelIds = listOf(first.id))
        document = document.copy(levelCatalog = document.levelCatalog.copy(levels = listOf(first, second)))
    }

    @AfterTest
    fun tearDown() {
        EditorFixtures.projectOf(tempRoot).toFile().deleteRecursively()
    }

    @Test
    fun `every creatable catalog starts a new entry that validates without errors`() {
        CatalogCollection.creatable.forEach { collection ->
            val id = "new_${collection.label}"
            val result = session.create(collection, id)

            assertIs<CreateResult.Success>(result, collection.label)
            assertEquals(collection.selectionOf(id), result.newSelection)
            val context = ValidationContext(document, tempRoot, result.newSelection)
            val errors = ValidatorRegistry.validate(result.newSelection, context)
                .filter { it.severity == Severity.ERROR }
            assertEquals(emptyList(), errors, collection.label)
        }
    }

    @Test
    fun `products, workers and machines can be created into an empty shop catalog`() {
        val empty = ShopCatalog(workers = emptyList(), machines = emptyList(), products = emptyList())
        document = document.copy(shopCatalog = empty)

        listOf(ProductCollection, WorkerCollection, MachineCollection).forEach { collection ->
            assertIs<CreateResult.Success>(session.create(collection, "first"), collection.label)
        }

        assertEquals(listOf("first"), ProductCollection.ids(document))
        assertEquals(listOf("first"), WorkerCollection.ids(document))
        assertEquals(listOf("first"), MachineCollection.ids(document))
        assertEquals("product_first", ProductCollection.find(document, "first")!!.skin)
        assertEquals("first", MachineCollection.find(document, "first")!!.recipe!!.outputProductId)
    }

    @Test
    fun `a product id taken already is a collision`() {
        val existing = ProductCollection.ids(document).first()
        assertIs<CreateResult.Collision>(session.create(ProductCollection, existing))
        assertTrue(session.create(ProductCollection, " ") is CreateResult.InvalidId)
        assertEquals(AssetSelection.Product("x"), ProductCollection.selectionOf("x"))
    }
}
