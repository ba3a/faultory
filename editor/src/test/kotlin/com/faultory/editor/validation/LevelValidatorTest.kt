package com.faultory.editor.validation

import com.faultory.editor.model.BuildingCollection
import com.faultory.core.content.FixtureProfile
import com.faultory.core.content.LevelContentCheck
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.MachineType
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.CountScope
import com.faultory.core.encounters.NamedCondition
import com.faultory.editor.model.EditorDocument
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
import kotlin.test.assertTrue

class LevelValidatorTest {

    private lateinit var tempRoot: Path
    private lateinit var document: EditorDocument

    @BeforeTest
    fun setUp() {
        tempRoot = copyFixturesToTempDir()
        val loaded = AssetRepository(tempRoot).load()
        // Without a building every level would carry the map's warning.
        val building = BuildingCollection.blank(loaded, "hall")
        document = BuildingCollection.add(loaded, building)
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    @Test
    fun `valid level produces no issues`() {
        val issues = validate(AssetSelection.Level("wheel-works"))
        assertTrue(issues.isEmpty(), "expected no issues but got $issues")
    }

    @Test
    fun `unknown selection id produces no issues`() {
        val issues = validate(AssetSelection.Level("does-not-exist"))
        assertTrue(issues.isEmpty())
    }

    @Test
    fun `unknown recommended and supplying levels are errors`() {
        val original = document.levelCatalog.levels.single()
        val edited = original.copy(recommendedNextLevelId = "gone", supplyingLevelIds = listOf("lost"))
        document = document.copy(levelCatalog = document.levelCatalog.copy(levels = listOf(edited)))

        val fields = validate(AssetSelection.Level("wheel-works"))
            .filter { it.severity == Severity.ERROR && "resolve to a level" in it.message }
            .map { it.fieldName }

        assertEquals(listOf("recommendedNextLevelId", "supplyingLevelIds[0]"), fields)
    }

    @Test
    fun `duplicate id is an error`() {
        val original = document.levelCatalog.levels.single()
        document = document.copy(levelCatalog = document.levelCatalog.copy(
            levels = listOf(original, original.copy(shopAssetPath = "shops/other.json")),
        ))

        val issues = validate(AssetSelection.Level(original.id))

        assertEquals(1, issues.size)
        assertEquals("id", issues.single().fieldName)
        assertTrue(issues.single().message.contains("Duplicate"))
    }

    @Test
    fun `unresolved worker ids are errors`() {
        replaceSingleLevel { it.copy(availableWorkerIds = listOf("missing-worker")) }
        val issues = validate(AssetSelection.Level("wheel-works"))
        assertTrue(issues.any { it.fieldName == "availableWorkerIds[0]" })
    }

    @Test
    fun `unresolved machine ids are errors`() {
        replaceSingleLevel { it.copy(availableMachineIds = listOf("missing-machine")) }
        val issues = validate(AssetSelection.Level("wheel-works"))
        assertTrue(issues.any { it.fieldName == "availableMachineIds[0]" })
    }

    @Test
    fun `a level that lists a counter item is an error`() {
        val catalog = document.shopCatalog
        val item = catalog.machines.first()
            .copy(id = "box", type = MachineType.FIXTURE, recipe = null, fixtureProfile = FixtureProfile.Area())
        document = document.copy(shopCatalog = catalog.copy(machines = catalog.machines + item))
        assertEquals(emptyList(), validate(AssetSelection.Level("wheel-works")))

        val level = document.levelCatalog.levels.single()
        val listing = level.copy(availableMachineIds = level.availableMachineIds + "box")
        document = document.copy(levelCatalog = document.levelCatalog.copy(levels = listOf(listing)))

        val issue = validate(AssetSelection.Level("wheel-works")).single()
        assertEquals("availableMachineIds[${level.availableMachineIds.size}]", issue.fieldName)
        assertEquals(Severity.ERROR, issue.severity)
    }

    @Test
    fun `unresolved upgrade ids are reported once`() {
        replaceSingleLevel { it.copy(availableUpgradeIds = listOf("missing-upgrade")) }
        val issues = validate(AssetSelection.Level("wheel-works"))
        assertEquals(listOf("availableUpgradeIds[0]"), issues.map { it.fieldName })
    }

    @Test
    fun `an item that cannot work in the level is an error`() {
        replaceSingleLevel { it.copy(availableWorkerIds = emptyList()) }
        val level = document.levelCatalog.levels.single()

        val issues = validate(AssetSelection.Level("wheel-works"))

        val problem = LevelContentCheck.problems(level, listOf(level), document.shopCatalog).single()
        assertEquals(listOf(problem.message), issues.map { it.message })
        assertEquals("availableMachineIds[0]", issues.single().fieldName)
    }

    @Test
    fun `missing shopAssetPath is an error`() {
        replaceSingleLevel { it.copy(shopAssetPath = "shops/missing.json") }
        val issues = validate(AssetSelection.Level("wheel-works"))
        assertTrue(issues.any { it.fieldName == "shopAssetPath" })
    }

    @Test
    fun `shopAssetPath pointing to a directory is an error`() {
        replaceSingleLevel { it.copy(shopAssetPath = "shops") }
        val issues = validate(AssetSelection.Level("wheel-works"))
        assertTrue(issues.any { it.fieldName == "shopAssetPath" })
    }

    @Test
    fun `a condition reading a map counter is a warning, through named conditions too`() {
        val counter = Condition.CounterAtLeast("map.actorEntered", CountScope.ALL_LEVELS, atLeast = 1)
        replaceSingleLevel { it.copy(unlockCondition = Condition.And(listOf(Condition.Ref("idle")))) }
        document = document.copy(
            conditionLibrary = ConditionLibrary(listOf(NamedCondition("idle", Condition.Not(counter))))
        )

        val issue = validate(AssetSelection.Level("wheel-works")).single()

        assertEquals(Severity.WARNING, issue.severity)
        assertEquals("unlockCondition", issue.fieldName)
        assertTrue("map.actorEntered" in issue.message)
    }

    private fun validate(selection: AssetSelection.Level): List<ValidationIssue> {
        return LevelValidator.validate(selection, ValidationContext(document, tempRoot, selection))
    }

    private fun replaceSingleLevel(mutator: (LevelDefinition) -> LevelDefinition) {
        val level = document.levelCatalog.levels.single()
        document = document.copy(levelCatalog = document.levelCatalog.copy(levels = listOf(mutator(level))))
    }

    private fun fixtureRoot(): Path {
        val url = LevelValidatorTest::class.java.classLoader.getResource("assets")
            ?: error("fixture 'assets/' not found on test classpath")
        return Paths.get(url.toURI())
    }

    private fun copyFixturesToTempDir(): Path {
        val source = fixtureRoot()
        val dest = createTempDirectory("level-validator-")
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
