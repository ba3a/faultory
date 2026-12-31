package com.faultory.balance

import com.faultory.balance.tool.handleGetValue
import com.faultory.balance.tool.handleScenarioDiff
import com.faultory.balance.tool.handleScenarioExport
import com.faultory.core.content.LevelWave
import com.faultory.core.content.VisitorGroup
import com.faultory.core.content.WaveContent
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Tuning `visitors.json`, over a copy of the shipped content that has one visitor in it. */
class VisitorOverlayTest {
    @TempDir
    lateinit var tempDir: Path

    private val content by lazy { ContentManager(tempDir.resolve("assets")) }
    private val scenarios by lazy { ScenarioStore(tempDir.resolve("scenarios").createDirectories()) }

    @BeforeTest
    fun copyContent() {
        for (folder in listOf("content", "shops")) {
            TestAssets.root.resolve(folder).toFile().copyRecursively(tempDir.resolve("assets/$folder").toFile())
        }
        tempDir.resolve("assets/content/visitors.json")
            .writeText("""{"visitors": [{"id": "guest", "workerId": "cleaner-basic", "visitSeconds": 20.0}]}""")
    }

    private fun set(path: String, value: Float) = PatchOperation(PatchOp.SET, path, JsonPrimitive(value))

    @Test
    fun `a scenario patches a visitor and its content hash changes`() {
        scenarios.create("longer", patches = listOf(set(VISIT_SECONDS, 45f)), baseHash = content.baseHash)

        val tuned = content.tunedContent(scenarios.get("longer"))

        assertEquals(45f, tuned.visitorCatalog.visitors.single().visitSeconds)
        assertNotEquals(content.baseHash, content.contentHash(tuned))
    }

    @Test
    fun `the tools read, compare and export a patched visitor by its path`() {
        scenarios.create("longer", patches = listOf(set(VISIT_SECONDS, 45f)), baseHash = content.baseHash)
        fun args(vararg pairs: Pair<String, String>) = JsonObject(pairs.toMap().mapValues { JsonPrimitive(it.value) })

        val paths = JsonObject(
            args("scenario" to "longer") + ("paths" to JsonArray(listOf(JsonPrimitive(VISIT_SECONDS))))
        )
        val value = handleGetValue(content, scenarios, paths).jsonArray.single().jsonObject
        assertEquals("45.0", value.getValue("tuned").toString())

        val diff = handleScenarioDiff(content, scenarios, args("a" to ScenarioStore.BASELINE_ID, "b" to "longer"))
        assertEquals(JsonPrimitive(VISIT_SECONDS), diff.jsonArray.single().jsonObject["path"])
        val exported = handleScenarioExport(content, scenarios, args("id" to "longer")).jsonObject
        assertEquals(JsonPrimitive(VISIT_SECONDS), exported.getValue("ops").jsonArray.single().jsonObject["path"])
    }

    @Test
    fun `the numbers of a behaviour can be patched even when the file leaves them out`() {
        val patch = PatchOperation(PatchOp.SET, "visitors/guest/behaviour/distanceTiles", JsonPrimitive(0))

        val warnings = OverlayApplier.apply(content.baseContent, listOf(patch)).warnings

        assertEquals("visitors/guest/behaviour/distanceTiles=0 must be positive", warnings.single())
    }

    @Test
    fun `visit times and waves out of range are warnings`() {
        val base = content.baseContent
        val waves = listOf(
            LevelWave("late", 1_000f, -1f, WaveContent.Visitors(listOf(VisitorGroup("guest", 0, "west"))))
        )
        val withWave = base.copy(
            levelCatalog = base.levelCatalog.copy(
                levels = base.levelCatalog.levels.map { if (it.id == "wheel-works") it.copy(waves = waves) else it }
            )
        )

        val warnings = OverlayApplier.apply(withWave, listOf(set(VISIT_SECONDS, 0f))).warnings

        assertEquals(4, warnings.size, "$warnings")
        assertTrue(warnings.any { it.startsWith(VISIT_SECONDS) })
        assertTrue(OverlayApplier.apply(withWave, listOf(set("levels/wheel-works/waves/late/startSeconds", 5f)))
            .warnings.none { "startSeconds" in it })
    }

    @Test
    fun `a group of a wave is patched by its place`() {
        val base = content.baseContent
        val wave = LevelWave("w", 10f, content = WaveContent.Visitors(listOf(VisitorGroup("guest", 1, "west"))))
        val withWave = base.copy(
            levelCatalog = base.levelCatalog.copy(
                levels = base.levelCatalog.levels.map {
                    if (it.id == "wheel-works") it.copy(waves = listOf(wave)) else it
                }
            )
        )
        fun patch(place: Int) =
            PatchOperation(PatchOp.SET, "levels/wheel-works/waves/w/content/groups/$place/count", JsonPrimitive(4))

        val tuned = OverlayApplier.apply(withWave, listOf(patch(0))).content

        val patched = tuned.levelCatalog.levels.first { it.id == "wheel-works" }.waves.single().content
        assertEquals(4, (patched as WaveContent.Visitors).groups.single().count)
        assertFailsWith<OverlayException> { OverlayApplier.apply(withWave, listOf(patch(1))) }
    }

    @Test
    fun `doors are geometry`() {
        assertFailsWith<OverlayException> {
            OverlayApplier.apply(content.baseContent, listOf(set("blueprint/wheel-works/doors", 0f)))
        }.also { assertEquals("READ_ONLY_PATH", it.code) }
    }

    private companion object {
        const val VISIT_SECONDS = "visitors/guest/visitSeconds"
    }
}
