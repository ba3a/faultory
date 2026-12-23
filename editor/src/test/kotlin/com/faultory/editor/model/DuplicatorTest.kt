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
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DuplicatorTest {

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
    fun `duplicates product with new id and marks dirty`() {
        val original = document.shopCatalog.products.single()

        val result = session.duplicate(AssetSelection.Product(original.id), "wheel-copy")

        assertIs<DuplicateResult.Success>(result)
        assertEquals(AssetSelection.Product("wheel-copy"), result.newSelection)
        assertEquals(listOf(original.id, "wheel-copy"), document.shopCatalog.products.map { it.id })
        assertTrue(session.isDirty)
    }

    @Test
    fun `duplicates worker with new id`() {
        val original = document.shopCatalog.workers.single()

        val result = session.duplicate(AssetSelection.Worker(original.id), "senior-inspector")

        assertIs<DuplicateResult.Success>(result)
        assertEquals(2, document.shopCatalog.workers.size)
        assertTrue(document.shopCatalog.workers.any { it.id == "senior-inspector" })
    }

    @Test
    fun `duplicates machine with new id`() {
        val original = document.shopCatalog.machines.single()

        val result = session.duplicate(AssetSelection.Machine(original.id), "wheel-press-mk2")

        assertIs<DuplicateResult.Success>(result)
        assertEquals(2, document.shopCatalog.machines.size)
        assertTrue(document.shopCatalog.machines.any { it.id == "wheel-press-mk2" })
    }

    @Test
    fun `duplicates level with new id`() {
        val original = document.levelCatalog.levels.single()

        val result = session.duplicate(AssetSelection.Level(original.id), "wheel-works-2")

        assertIs<DuplicateResult.Success>(result)
        assertEquals(2, document.levelCatalog.levels.size)
        assertTrue(document.levelCatalog.levels.any { it.id == "wheel-works-2" })
    }

    @Test
    fun `duplicates blueprint with new id and path`() {
        val (originalPath, _) = document.blueprints.entries.single()

        val result = session.duplicate(AssetSelection.Blueprint(originalPath), "wheel-works-copy")

        assertIs<DuplicateResult.Success>(result)
        assertEquals(AssetSelection.Blueprint("shops/wheel-works-copy.json"), result.newSelection)
        val copy = document.blueprints["shops/wheel-works-copy.json"]
        assertTrue(copy != null, "expected duplicated blueprint at new path")
        assertEquals("wheel-works-copy", copy.id)
    }

    @Test
    fun `product id collision is rejected`() {
        val original = document.shopCatalog.products.single()

        val result = session.duplicate(AssetSelection.Product(original.id), original.id)

        assertIs<DuplicateResult.Collision>(result)
        assertEquals(1, document.shopCatalog.products.size)
        assertTrue(!session.isDirty)
    }

    @Test
    fun `worker id collision is rejected`() {
        val original = document.shopCatalog.workers.single()

        val result = session.duplicate(AssetSelection.Worker(original.id), original.id)

        assertIs<DuplicateResult.Collision>(result)
        assertEquals(1, document.shopCatalog.workers.size)
    }

    @Test
    fun `machine id collision is rejected`() {
        val original = document.shopCatalog.machines.single()

        val result = session.duplicate(AssetSelection.Machine(original.id), original.id)

        assertIs<DuplicateResult.Collision>(result)
        assertEquals(1, document.shopCatalog.machines.size)
    }

    @Test
    fun `level id collision is rejected`() {
        val original = document.levelCatalog.levels.single()

        val result = session.duplicate(AssetSelection.Level(original.id), original.id)

        assertIs<DuplicateResult.Collision>(result)
        assertEquals(1, document.levelCatalog.levels.size)
    }

    @Test
    fun `blueprint path collision is rejected`() {
        val (originalPath, blueprint) = document.blueprints.entries.single()

        val result = session.duplicate(AssetSelection.Blueprint(originalPath), blueprint.id)

        assertIs<DuplicateResult.Collision>(result)
        assertEquals(1, document.blueprints.size)
    }

    @Test
    fun `blank id is rejected`() {
        val original = document.shopCatalog.products.single()

        val result = session.duplicate(AssetSelection.Product(original.id), "")

        assertIs<DuplicateResult.InvalidId>(result)
        assertTrue(!session.isDirty)
    }

    @Test
    fun `missing source is reported`() {
        val result = session.duplicate(AssetSelection.Product("nonexistent"), "copy")

        assertIs<DuplicateResult.NotFound>(result)
    }

    @Test
    fun `duplicated product persists through save`() {
        val original = document.shopCatalog.products.single()
        session.duplicate(AssetSelection.Product(original.id), "wheel-copy")

        session.save()

        val reloaded = AssetRepository(tempRoot).load()
        assertTrue(reloaded.shopCatalog.products.any { it.id == "wheel-copy" })
    }

    private fun fixtureRoot(): Path {
        val url = DuplicatorTest::class.java.classLoader.getResource("assets")
            ?: error("fixture 'assets/' not found on test classpath")
        return Paths.get(url.toURI())
    }

    private fun copyFixturesToTempDir(): Path {
        val source = fixtureRoot()
        val dest = createTempDirectory("duplicator-")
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
