package com.faultory.editor.backup

import com.faultory.core.content.MachineType
import com.faultory.core.shop.MachineSlot
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.repository.EditorJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackupServiceRestoreTest {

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
    fun `restore reverts mutations and writes pre-restore snapshot`() {
        val backupFile = BackupService(session).exportToDefaultDirectory()
        val originalShopCatalog = document.shopCatalog
        val originalLevelCatalog = document.levelCatalog
        val originalBlueprints = document.blueprints.toMap()

        mutateProduct(saleValue = 999)

        val restoreClock = Clock.fixed(Instant.parse("2026-05-01T10:00:00Z"), ZoneOffset.UTC)
        val service = BackupService(session, restoreClock)

        val result = service.restore(backupFile)

        assertEquals(originalShopCatalog, document.shopCatalog)
        assertEquals(originalLevelCatalog, document.levelCatalog)
        assertEquals(originalBlueprints, document.blueprints)
        assertEquals(
            tempRoot.resolve("${BackupService.DEFAULT_DIR}/pre-restore-20260501T100000Z.json"),
            result.preRestoreSnapshot,
        )
        assertTrue(Files.isRegularFile(result.preRestoreSnapshot))
    }

    @Test
    fun `pre-restore snapshot captures state at restore time`() {
        val backupFile = BackupService(session).exportToDefaultDirectory()
        mutateProduct(saleValue = 777)
        val mutatedCatalog = document.shopCatalog

        val restoreClock = Clock.fixed(Instant.parse("2026-05-01T10:00:00Z"), ZoneOffset.UTC)
        val result = BackupService(session, restoreClock).restore(backupFile)

        val preRestoreBundle = EditorJson.instance.decodeFromString<BackupBundle>(
            result.preRestoreSnapshot.toFile().readText(Charsets.UTF_8)
        )
        assertEquals(mutatedCatalog, preRestoreBundle.document.shopCatalog)
    }

    @Test
    fun `restore persists to disk so a fresh repository sees the reverted content`() {
        val backupFile = BackupService(session).exportToDefaultDirectory()
        val originalCatalog = document.shopCatalog
        mutateProduct(saleValue = 1)

        BackupService(session).restore(backupFile)

        val reloaded = AssetRepository(tempRoot).load()
        assertEquals(originalCatalog, reloaded.shopCatalog)
    }

    @Test
    fun `restore deletes blueprint files not present in the bundle`() {
        val backupFile = BackupService(session).exportToDefaultDirectory()
        val extraBlueprint = document.blueprints.values.first().copy(
            id = "extra-blueprint",
            machineSlots = listOf(MachineSlot(id = "m1", type = MachineType.PRODUCER, x = 0f, y = 0f)),
        )
        val extraPath = "shops/extra.json"
        document = document.copy(blueprints = document.blueprints + (extraPath to extraBlueprint))
        session.save()
        assertTrue(Files.isRegularFile(tempRoot.resolve(extraPath)))

        BackupService(session).restore(backupFile)

        assertFalse(Files.exists(tempRoot.resolve(extraPath)))
        assertFalse(document.blueprints.containsKey(extraPath))
    }

    @Test
    fun `a backup that lacks a part or has another version changes nothing`() {
        val whole = EditorJson.instance.encodeToJsonElement(BackupService(session).snapshot()).jsonObject
        val parts = whole.getValue("document").jsonObject
        val before = document
        val broken = mapOf(
            "encounterCatalog" to whole + ("document" to JsonObject(parts - "encounterCatalog")),
            "version 3" to whole + ("version" to JsonPrimitive(3)),
        )

        broken.forEach { (problem, json) ->
            val file = tempRoot.resolve("broken.json")
            Files.writeString(file, JsonObject(json).toString())
            val failure = assertFailsWith<IllegalArgumentException> { BackupService(session).restore(file) }
            assertTrue(problem in failure.message.orEmpty(), failure.message)
        }

        assertEquals(before, document)
    }

    private fun mutateProduct(saleValue: Int) {
        val product = document.shopCatalog.products.single()
        document = document.copy(shopCatalog = document.shopCatalog.copy(
            products = listOf(product.copy(saleValue = saleValue)),
        ))
        session.save()
    }

    private fun fixtureRoot(): Path {
        val url = BackupServiceRestoreTest::class.java.classLoader.getResource("assets")
            ?: error("fixture 'assets/' not found on test classpath")
        return Paths.get(url.toURI())
    }

    private fun copyFixturesToTempDir(): Path {
        val source = fixtureRoot()
        val dest = createTempDirectory("backup-restore-")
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
