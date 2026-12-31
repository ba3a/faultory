package com.faultory.balance

import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.FixtureProfile
import com.faultory.core.content.GameContent
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

/** A counter item is tuned like a machine, and no bot takes it for a producer or a gate. */
class CounterItemBalanceTest {
    @TempDir
    lateinit var tempDir: Path

    private val box = MachineSpec(
        id = "box",
        level = 1,
        type = MachineType.FIXTURE,
        manuality = Manuality.AUTOMATIC,
        skin = "box",
        installCost = 1,
        operationDurationSeconds = 1f,
        fixtureProfile = FixtureProfile.Area()
    )

    @Test
    fun `a scenario tunes the numbers of a profile, and one that is not positive is a warning`() {
        val base = FileSystemContentSource(TestAssets.root).load()
        val content = base.copy(shopCatalog = base.shopCatalog.copy(machines = base.shopCatalog.machines + box))

        assertEquals(FixtureProfile.Area(7) to emptyList(), tuned(content, radius = 7))
        assertEquals(FixtureProfile.Area(0) to listOf("$RADIUS=0 must be positive"), tuned(content, radius = 0))
    }

    private fun tuned(content: GameContent, radius: Int): Pair<FixtureProfile?, List<String>> {
        val patch = PatchOperation(PatchOp.SET, RADIUS, JsonPrimitive(radius))
        val result = OverlayApplier.apply(content, listOf(patch))
        return result.content.shopCatalog.machines.last().fixtureProfile to result.warnings
    }

    @Test
    fun `every bot plays the same shift with a cheap counter item it does not know on sale`() {
        val withBox = tempDir.resolve("assets")
        for (folder in listOf("content", "shops")) {
            TestAssets.root.resolve(folder).toFile().copyRecursively(withBox.resolve(folder).toFile())
        }
        val catalog = withBox.resolve("content/shop-catalog.json")
        catalog.writeText(catalog.readText().replaceFirst("\"machines\": [", "\"machines\": [$BOX_JSON,"))

        for (bot in listOf("naive", "competent", "lesson", "first-timer", "lesson-blind")) {
            assertEquals(reports(TestAssets.root, bot), reports(withBox, bot), bot)
        }
    }

    private fun reports(assets: Path, bot: String): List<Any> {
        val content = ContentManager(assets)
        val scenarios = ScenarioStore(tempDir.resolve("scenarios").createDirectories())
        val request = RunRequest(
            scenarios = listOf(ScenarioStore.BASELINE_ID),
            levels = content.baseContent.levelCatalog.levels.map { it.id },
            player = PlayerSpec.BotSpec(bot),
            seeds = listOf(1L),
            seedCount = 1
        )
        return RunEngine(content, scenarios, PlanStore(tempDir)).run(request)
            .flatMap { cell -> cell.seedResults.map { it.report } }
    }

    private companion object {
        const val RADIUS = "catalog/machines/box/fixtureProfile/radiusTiles"
        const val BOX_JSON = """{"id": "box", "level": 1, "type": "FIXTURE", "manuality": "AUTOMATIC", "skin": "box",
            "installCost": 1, "operationDurationSeconds": 1.0, "fixtureProfile": {"type": "area"}}"""
    }
}
