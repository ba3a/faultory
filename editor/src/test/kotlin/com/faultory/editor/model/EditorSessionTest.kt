package com.faultory.editor.model

import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class EditorSessionTest {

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
        tempRoot = copyFixturesToTempDir()
        repository = AssetRepository(tempRoot)
        session = EditorSession(repository)
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    @Test
    fun `new session starts clean`() {
        assertFalse(session.isDirty)
    }

    @Test
    fun `a successful duplicate tells the tree exactly once`() {
        var structureChanges = 0
        session.addStructureListener { structureChanges++ }
        val product = document.shopCatalog.products.single()

        val result = session.duplicate(AssetSelection.Product(product.id), "${product.id}-copy")

        assertIs<DuplicateResult.Success>(result)
        assertEquals(1, structureChanges)
        assertTrue(session.isDirty)
    }

    @Test
    fun `a rejected duplicate leaves the tree and the dirty flag alone`() {
        var structureChanges = 0
        session.addStructureListener { structureChanges++ }
        val product = document.shopCatalog.products.single()

        assertIs<DuplicateResult.Collision>(session.duplicate(AssetSelection.Product(product.id), product.id))
        assertIs<DuplicateResult.InvalidId>(session.duplicate(AssetSelection.Product(product.id), " "))
        assertIs<DuplicateResult.NotFound>(session.duplicate(AssetSelection.Product("missing"), "copy"))

        assertEquals(0, structureChanges)
        assertFalse(session.isDirty)
    }

    @Test
    fun `renaming and deleting a worker or machine updates the allowed upgrades`() {
        val level = document.levelCatalog.levels.single()
        document = document.copy(levelCatalog = document.levelCatalog.copy(
            levels = listOf(level.copy(availableUpgradeIds = listOf("line-inspector", "wheel-press")))
        ))

        session.rename(AssetSelection.Worker("line-inspector"), "lead")
        session.rename(AssetSelection.Machine("wheel-press"), "press")
        assertEquals(listOf("lead", "press"), document.levelCatalog.levels.single().availableUpgradeIds)

        session.delete(AssetSelection.Worker("lead"))
        session.delete(AssetSelection.Machine("press"))
        assertEquals(emptyList(), document.levelCatalog.levels.single().availableUpgradeIds)
    }

    @Test
    fun `deleting a product that a recipe outputs is refused and changes nothing`() {
        val catalog = document.shopCatalog
        val output = catalog.machines.firstNotNullOf { it.recipe?.outputProductId }

        val result = session.delete(AssetSelection.Product(output))

        assertIs<DeleteResult.Refused>(result)
        assertEquals(catalog, document.shopCatalog)
        assertFalse(session.isDirty)
    }

    @Test
    fun `update of a product replaces entry by id and marks dirty`() {
        val originalProduct = document.shopCatalog.products.single()
        val updated = originalProduct.copy(saleValue = 99)

        session.update(ProductCollection, originalProduct.id, updated)

        assertTrue(session.isDirty)
        assertEquals(99, document.shopCatalog.products.single().saleValue)
    }

    @Test
    fun `update of a product with new id preserves list slot`() {
        val originalProduct = document.shopCatalog.products.single()
        val renamed = originalProduct.copy(id = "renamed-wheel")

        session.update(ProductCollection, originalProduct.id, renamed)

        assertTrue(session.isDirty)
        assertEquals(listOf("renamed-wheel"), document.shopCatalog.products.map { it.id })
    }

    @Test
    fun `updateWorker marks dirty and mutates catalog`() {
        val worker = document.shopCatalog.workers.single()
        val updated = worker.copy(hireCost = 42)

        session.update(WorkerCollection, worker.id, updated)

        assertTrue(session.isDirty)
        assertEquals(42, document.shopCatalog.workers.single().hireCost)
    }

    @Test
    fun `updateMachine marks dirty and mutates catalog`() {
        val machine = document.shopCatalog.machines.single()
        val updated = machine.copy(installCost = 777)

        session.update(MachineCollection, machine.id, updated)

        assertTrue(session.isDirty)
        assertEquals(777, document.shopCatalog.machines.single().installCost)
    }

    @Test
    fun `updateLevel marks dirty and mutates catalog`() {
        val level = document.levelCatalog.levels.single()
        val updated = level.copy(shopAssetPath = "shops/other.json")

        session.updateLevel(level.id, updated)

        assertTrue(session.isDirty)
        assertEquals("shops/other.json", document.levelCatalog.levels.single().shopAssetPath)
    }

    @Test
    fun `updateBlueprint marks dirty and replaces blueprint`() {
        val (path, blueprint) = document.blueprints.entries.single()
        val updated = blueprint.copy(shiftLengthSeconds = 77f)

        session.updateBlueprint(path, updated)

        assertTrue(session.isDirty)
        assertEquals(77f, document.blueprints.getValue(path).shiftLengthSeconds)
    }

    @Test
    fun `save clears dirty flag and persists changes to disk`() {
        val originalProduct = document.shopCatalog.products.single()
        session.update(ProductCollection, originalProduct.id, originalProduct.copy(saleValue = 55))
        assertTrue(session.isDirty)

        session.save()

        assertFalse(session.isDirty)
        val reloaded = repository.load()
        assertEquals(55, reloaded.shopCatalog.products.single().saleValue)
    }

    @Test
    fun `dirty listeners receive transitions`() {
        val observed = mutableListOf<Boolean>()
        session.addDirtyListener { observed += it }

        val product = document.shopCatalog.products.single()
        session.update(ProductCollection, product.id, product.copy(saleValue = 1))
        session.update(ProductCollection, product.id, product.copy(saleValue = 2))
        session.save()

        // initial subscribe (clean), mutate -> dirty, save -> clean
        assertEquals(listOf(false, true, false), observed)
    }

    @Test
    fun `update with unknown id is a no-op and does not mark dirty`() {
        val originalProduct = document.shopCatalog.products.single()

        session.update(ProductCollection, "does-not-exist", originalProduct.copy(saleValue = 1))

        assertFalse(session.isDirty)
        assertEquals(originalProduct, document.shopCatalog.products.single())
    }

    private fun fixtureRoot(): Path {
        val url = EditorSessionTest::class.java.classLoader.getResource("assets")
            ?: error("fixture 'assets/' not found on test classpath")
        return Paths.get(url.toURI())
    }

    private fun copyFixturesToTempDir(): Path {
        val source = fixtureRoot()
        val dest = createTempDirectory("editor-session-")
        Files.walk(source).use { stream ->
            stream.forEach { src ->
                val rel = source.relativize(src)
                val target = dest.resolve(rel.toString())
                if (Files.isDirectory(src)) {
                    Files.createDirectories(target)
                } else {
                    Files.createDirectories(target.parent)
                    Files.copy(src, target, StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
        return dest
    }
}
