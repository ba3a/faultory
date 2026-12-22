package com.faultory.editor.repository

import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.WorkerRole
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AssetRepositoryLoadTest {
    private fun fixtureRoot(): Path {
        val url = AssetRepositoryLoadTest::class.java.classLoader.getResource("assets")
            ?: error("fixture 'assets/' not found on test classpath")
        return Paths.get(url.toURI())
    }

    @Test
    fun `loads shop catalog products workers and machines from fixtures`() {
        val repo = AssetRepository(fixtureRoot())

        assertEquals(listOf("wheel"), repo.shopCatalog.products.map { it.id })
        assertEquals(22, repo.shopCatalog.products.single().saleValue)

        val worker = repo.shopCatalog.workers.single()
        assertEquals("line-inspector", worker.id)
        assertEquals(listOf(WorkerRole.PRODUCER_OPERATOR), worker.roleProfiles.map { it.role })

        val machine = repo.shopCatalog.machines.single()
        assertEquals("wheel-press", machine.id)
        assertEquals(MachineType.PRODUCER, machine.type)
        assertEquals(Manuality.HUMAN_OPERATED, machine.manuality)
        assertEquals("wheel", machine.recipe?.outputProductId)
    }

    @Test
    fun `loads level catalog from fixtures`() {
        val repo = AssetRepository(fixtureRoot())

        val level = repo.levelCatalog.levels.single()
        assertEquals("wheel-works", level.id)
        assertEquals("shops/wheel-works.json", level.shopAssetPath)
        assertEquals(listOf("line-inspector"), level.availableWorkerIds)
        assertEquals(listOf("wheel-press"), level.availableMachineIds)
    }

    @Test
    fun `enumerates blueprints keyed by shopAssetPath`() {
        val repo = AssetRepository(fixtureRoot())

        assertEquals(setOf("shops/wheel-works.json"), repo.blueprints.keys)
        val blueprint = assertNotNull(repo.blueprints["shops/wheel-works.json"])
        assertEquals("wheel-works", blueprint.id)
        assertEquals(1, blueprint.conveyorBelts.size)
        assertEquals(2, blueprint.conveyorBelts.single().checkpoints.size)
    }

    @Test
    fun `working copies are mutable vars`() {
        val repo = AssetRepository(fixtureRoot())

        val swapped = repo.shopCatalog.copy(products = emptyList())
        repo.shopCatalog = swapped
        assertTrue(repo.shopCatalog.products.isEmpty())
    }

    @Test
    fun `writeAll round-trips catalogs and blueprints through disk`() {
        val tempRoot = copyFixturesToTempDir()
        try {
            val repo = AssetRepository(tempRoot)

            val mutatedProduct = repo.shopCatalog.products.single().copy(saleValue = 99)
            repo.shopCatalog = repo.shopCatalog.copy(products = listOf(mutatedProduct))

            val mutatedLevel = repo.levelCatalog.levels.single().copy(shopAssetPath = "shops/edited.json")
            repo.levelCatalog = repo.levelCatalog.copy(levels = listOf(mutatedLevel))

            val blueprintKey = repo.blueprints.keys.single()
            val mutatedBlueprint = repo.blueprints.getValue(blueprintKey).copy(displayName = "Wheel Works (edited)")
            repo.blueprints[blueprintKey] = mutatedBlueprint

            repo.writeAll()

            val reloaded = AssetRepository(tempRoot)

            assertEquals(repo.shopCatalog, reloaded.shopCatalog)
            assertEquals(repo.levelCatalog, reloaded.levelCatalog)
            assertEquals(repo.blueprints.toMap(), reloaded.blueprints.toMap())
            assertEquals(99, reloaded.shopCatalog.products.single().saleValue)
            assertEquals("shops/edited.json", reloaded.levelCatalog.levels.single().shopAssetPath)
            assertEquals("Wheel Works (edited)", reloaded.blueprints.getValue(blueprintKey).displayName)
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }

    private fun copyFixturesToTempDir(): Path {
        val source = fixtureRoot()
        val dest = createTempDirectory("asset-repo-write-")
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
