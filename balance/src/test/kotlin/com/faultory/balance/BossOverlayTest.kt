package com.faultory.balance

import com.faultory.core.content.FileSystemContentSource
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertNotEquals

/** Every number of a boss level can be tuned. */
class BossOverlayTest {
    private val content = FileSystemContentSource(TestAssets.root).load()

    @Test
    fun `a scenario changes every number of the cat`() {
        val level = "levels/cat-visit"
        assertTunable(
            whole = listOf(
                "catalog/workers/cat/walkSpeed",
                "catalog/machines/cardboard-box/installCost",
                "catalog/machines/cardboard-box/fixtureProfile/radiusTiles",
                "$level/startingCash",
                "$level/starThresholds/oneStar",
                "$level/waves/two-cats/content/groups/0/count"
            ),
            fractions = listOf(
                "visitors/cat/visitSeconds",
                "visitors/cat/behaviour/sitSeconds",
                "catalog/machines/cardboard-box/fixtureProfile/staySeconds",
                "$level/waves/first-cat/startSeconds",
                "$level/waves/first-cat/warningSeconds",
                "blueprint/cat-visit/shiftLengthSeconds",
                "blueprint/cat-visit/qualityThresholdPercent"
            )
        )
    }

    @Test
    fun `a scenario changes every number of the party`() {
        val behaviour = "visitors/party-friend/behaviour"
        val level = "levels/office-party"
        val whole = listOf(
            "$behaviour/radiusTiles",
            "catalog/workers/party-friend/walkSpeed",
            "catalog/machines/snack-table/installCost",
            "catalog/machines/snack-table/fixtureProfile/radiusTiles",
            "catalog/machines/snack-table/fixtureProfile/effectRadiusTiles",
            "catalog/machines/coffee-machine/installCost",
            "catalog/machines/coffee-machine/fixtureProfile/radiusTiles",
            "$level/startingCash",
            "$level/starThresholds/oneStar",
            "$level/waves/first-friends/content/groups/0/count",
            "$level/waves/whole-office/content/groups/1/count"
        )
        val fractions = listOf(
            "visitors/party-friend/visitSeconds",
            "$behaviour/tableSeconds",
            "$behaviour/tipsySeconds",
            "$behaviour/tipsyDefectChance",
            "$behaviour/tipsyDetectionFactor",
            "catalog/machines/coffee-machine/fixtureProfile/tipsySeconds",
            "$level/waves/first-friends/startSeconds",
            "$level/waves/first-friends/warningSeconds",
            "$level/waves/whole-office/startSeconds",
            "blueprint/office-party/shiftLengthSeconds",
            "blueprint/office-party/qualityThresholdPercent"
        )

        assertTunable(whole, fractions)
    }

    private fun assertTunable(whole: List<String>, fractions: List<String>) {
        val values = whole.associateWith { JsonPrimitive(4) } + fractions.associateWith { JsonPrimitive(0.75f) }
        for ((path, value) in values) {
            val tuned = OverlayApplier.apply(content, listOf(PatchOperation(PatchOp.SET, path, value))).content
            assertNotEquals(content, tuned, path)
        }
    }
}
