package com.faultory.editor.validation

import com.faultory.core.content.MachineType
import com.faultory.core.shop.BeltNode
import com.faultory.core.shop.ConveyorBelt
import com.faultory.core.shop.MachineSlot
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.TileRect
import com.faultory.core.shop.WorkerSpawnPoint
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

class BlueprintValidatorTest {

    private lateinit var tempRoot: Path
    private lateinit var document: EditorDocument
    private val blueprintKey = "shops/wheel-works.json"

    @BeforeTest
    fun setUp() {
        tempRoot = copyFixturesToTempDir()
        document = AssetRepository(tempRoot).load()
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    @Test
    fun `valid blueprint produces no issues`() {
        val issues = validate(AssetSelection.Blueprint(blueprintKey))
        assertTrue(issues.isEmpty(), "expected no issues but got $issues")
    }

    @Test
    fun `unknown blueprint path produces no issues`() {
        val issues = validate(AssetSelection.Blueprint("shops/does-not-exist.json"))
        assertTrue(issues.isEmpty())
    }

    @Test
    fun `duplicate machine slot positions are errors`() {
        mutateBlueprint {
            it.copy(
                machineSlots = listOf(
                    MachineSlot(id = "a", type = MachineType.PRODUCER, x = 100f, y = 200f),
                    MachineSlot(id = "b", type = MachineType.PRODUCER, x = 100f, y = 200f),
                ),
            )
        }

        val issues = validate(AssetSelection.Blueprint(blueprintKey))

        assertTrue(issues.any { it.fieldName == "machineSlots[1]" })
    }

    @Test
    fun `distinct machine slot positions are accepted`() {
        mutateBlueprint {
            it.copy(
                machineSlots = listOf(
                    MachineSlot(id = "a", type = MachineType.PRODUCER, x = 100f, y = 200f),
                    MachineSlot(id = "b", type = MachineType.PRODUCER, x = 100f, y = 300f),
                ),
            )
        }

        val issues = validate(AssetSelection.Blueprint(blueprintKey))

        assertTrue(issues.none { it.fieldName?.startsWith("machineSlots") == true })
    }

    @Test
    fun `belt with fewer than two checkpoints is an error`() {
        mutateBlueprint {
            it.copy(conveyorBelts = listOf(ConveyorBelt(id = "stub", checkpoints = listOf(BeltNode(0f, 0f)))))
        }

        val issues = validate(AssetSelection.Blueprint(blueprintKey))

        assertTrue(issues.any { it.fieldName == "conveyorBelts[0].checkpoints" })
    }

    @Test
    fun `belt with zero-length segment is an error`() {
        mutateBlueprint {
            it.copy(
                conveyorBelts = listOf(
                    ConveyorBelt(
                        id = "degenerate",
                        checkpoints = listOf(
                            BeltNode(0f, 0f),
                            BeltNode(0f, 0f),
                        ),
                    ),
                ),
            )
        }

        val issues = validate(AssetSelection.Blueprint(blueprintKey))

        assertTrue(issues.any { it.fieldName == "conveyorBelts[0].checkpoints[1]" })
    }

    @Test
    fun `belt with distinct checkpoints is accepted`() {
        mutateBlueprint {
            it.copy(
                conveyorBelts = listOf(
                    ConveyorBelt(
                        id = "good",
                        checkpoints = listOf(
                            BeltNode(0f, 200f),
                            BeltNode(200f, 200f),
                            BeltNode(200f, 400f),
                        ),
                    ),
                ),
            )
        }

        val issues = validate(AssetSelection.Blueprint(blueprintKey))

        assertTrue(issues.none { it.fieldName?.startsWith("conveyorBelts") == true })
    }

    @Test
    fun `empty floor is an error`() {
        mutateBlueprint { it.copy(floor = TileRect(x = 0, y = 4, width = 0, height = 16)) }

        val issues = validate(AssetSelection.Blueprint(blueprintKey))

        assertTrue(issues.any { it.severity == Severity.ERROR && it.fieldName == "floor" })
    }

    @Test
    fun `belt leaving the floor is an error`() {
        mutateBlueprint {
            it.copy(
                conveyorBelts = listOf(
                    ConveyorBelt(id = "runaway", checkpoints = listOf(BeltNode(200f, 200f), BeltNode(200f, 40f))),
                ),
            )
        }

        val issues = validate(AssetSelection.Blueprint(blueprintKey))

        assertTrue(issues.any { it.severity == Severity.ERROR && it.fieldName == "conveyorBelts[0]" })
    }

    @Test
    fun `machine slot outside the floor is an error`() {
        mutateBlueprint {
            it.copy(machineSlots = listOf(MachineSlot(id = "a", type = MachineType.PRODUCER, x = 100f, y = 20f)))
        }

        val issues = validate(AssetSelection.Blueprint(blueprintKey))

        assertTrue(issues.any { it.severity == Severity.ERROR && it.fieldName == "machineSlots[0]" })
    }

    @Test
    fun `worker spawn point outside the floor is an error`() {
        mutateBlueprint {
            it.copy(workerSpawnPoints = listOf(WorkerSpawnPoint(id = "s", x = 1700f, y = 300f)))
        }

        val issues = validate(AssetSelection.Blueprint(blueprintKey))

        assertTrue(issues.any { it.severity == Severity.ERROR && it.fieldName == "workerSpawnPoints[0]" })
    }

    @Test
    fun `an offset floor accepts belts placed on it`() {
        mutateBlueprint {
            it.copy(
                floor = TileRect(x = -10, y = -5, width = 12, height = 8),
                conveyorBelts = listOf(
                    ConveyorBelt(id = "west", checkpoints = listOf(BeltNode(-400f, -200f), BeltNode(40f, -200f))),
                ),
            )
        }

        val issues = validate(AssetSelection.Blueprint(blueprintKey))

        assertTrue(issues.none { it.fieldName?.startsWith("conveyorBelts") == true }, "got $issues")
    }

    @Test
    fun `camera rest that does not cover the floor is an error`() {
        mutateBlueprint {
            it.copy(camera = it.camera.copy(rest = TileRect(x = 2, y = 4, width = 38, height = 16)))
        }

        val issues = validate(AssetSelection.Blueprint(blueprintKey))

        assertTrue(issues.any { it.severity == Severity.ERROR && it.fieldName == "camera.rest" })
    }

    @Test
    fun `camera limit that does not cover the rest is an error`() {
        mutateBlueprint {
            it.copy(camera = it.camera.copy(limit = TileRect(x = 0, y = 4, width = 30, height = 16)))
        }

        val issues = validate(AssetSelection.Blueprint(blueprintKey))

        assertTrue(issues.any { it.severity == Severity.ERROR && it.fieldName == "camera.limit" })
    }

    @Test
    fun `camera limit too small for the half-zoom window is an error naming what it needs`() {
        mutateBlueprint {
            it.copy(camera = it.camera.copy(limit = TileRect(x = -10, y = 0, width = 60, height = 24)))
        }

        val issues = validate(AssetSelection.Blueprint(blueprintKey))

        val issue = issues.single { it.fieldName == "camera.limit" }
        assertEquals(Severity.ERROR, issue.severity)
        assertTrue("(x=-20, y=-4, 80x32)" in issue.message, issue.message)
    }

    private fun validate(selection: AssetSelection.Blueprint): List<ValidationIssue> {
        return BlueprintValidator.validate(selection, ValidationContext(document, tempRoot, selection))
    }

    private fun mutateBlueprint(mutator: (ShopBlueprint) -> ShopBlueprint) {
        val current = document.blueprints.getValue(blueprintKey)
        document = document.copy(blueprints = document.blueprints + (blueprintKey to mutator(current)))
    }

    private fun fixtureRoot(): Path {
        val url = BlueprintValidatorTest::class.java.classLoader.getResource("assets")
            ?: error("fixture 'assets/' not found on test classpath")
        return Paths.get(url.toURI())
    }

    private fun copyFixturesToTempDir(): Path {
        val source = fixtureRoot()
        val dest = createTempDirectory("blueprint-validator-")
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
