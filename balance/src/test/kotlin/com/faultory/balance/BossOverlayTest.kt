package com.faultory.balance

import com.faultory.core.content.FileSystemContentSource
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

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

    @Test
    fun `a scenario changes every number of the safety inspector`() {
        val behaviour = "visitors/safety-inspector/behaviour"
        val barrel = "catalog/machines/leaky-barrel"
        val level = "levels/safety-audit"
        assertTunable(
            whole = listOf(
                "$behaviour/radiusTiles",
                "$behaviour/strollTiles",
                "catalog/workers/safety-inspector/walkSpeed",
                "$barrel/installCost",
                "$barrel/fixtureProfile/radiusTiles",
                "$barrel/fixtureProfile/writeUpsPerVisit",
                "$level/startingCash",
                "$level/starThresholds/oneStar",
                "$level/waves/final-inspection/content/groups/0/count"
            ),
            fractions = listOf(
                "visitors/safety-inspector/visitSeconds",
                "$behaviour/speedFactor",
                "$behaviour/writeUpSeconds",
                "$behaviour/extraSeconds",
                "$behaviour/patienceSeconds",
                "$barrel/fixtureProfile/wetSeconds",
                "$barrel/fixtureProfile/repeatSeconds",
                "$level/waves/first-inspection/startSeconds",
                "$level/waves/first-inspection/warningSeconds",
                "blueprint/safety-audit/shiftLengthSeconds",
                "blueprint/safety-audit/qualityThresholdPercent"
            )
        )
    }

    @Test
    fun `a scenario changes every number of the agents, the desk and the costume`() {
        val behaviour = "visitors/agent/behaviour"
        val desk = "catalog/machines/paperwork-desk"
        val costume = "catalog/costumes/robot-costume"
        val level = "levels/agent-visit"
        assertTunable(
            whole = listOf(
                "$behaviour/radiusTiles",
                "$behaviour/strollTiles",
                "catalog/workers/agent/walkSpeed",
                "$desk/installCost",
                "$costume/price",
                "$level/startingCash",
                "$level/starThresholds/oneStar"
            ),
            fractions = listOf(
                "visitors/agent/visitSeconds",
                "$behaviour/absenceSeconds",
                "$behaviour/patienceSeconds",
                "$behaviour/paperCheckChance",
                "$behaviour/paperCheckSeconds",
                "$desk/fixtureProfile/formSeconds",
                "$costume/speedFactor",
                "$level/waves/first-agents/startSeconds",
                "$level/waves/first-agents/warningSeconds",
                "blueprint/agent-visit/shiftLengthSeconds",
                "blueprint/agent-visit/qualityThresholdPercent"
            )
        )
    }

    @Test
    fun `a scenario changes every number of the protest, the decoy and the rides`() {
        val behaviour = "visitors/protester/behaviour"
        val level = "levels/protest-day"
        val tuning = "blueprint/protest-day/floorTuning"
        assertTunable(
            whole = listOf(
                "$behaviour/machineLimit",
                "$behaviour/strollTiles",
                "catalog/workers/protester/walkSpeed",
                "catalog/machines/scrap-robot/installCost",
                "$level/startingCash",
                "$level/starThresholds/oneStar",
                "$tuning/machinePassFactor"
            ),
            fractions = listOf(
                "visitors/protester/visitSeconds",
                "$behaviour/breakSeconds",
                "$level/waves/first-march/startSeconds",
                "$level/waves/first-march/warningSeconds",
                "$tuning/beltCarryChance",
                "$tuning/machinePassJitterShare",
                "$tuning/repairSeconds",
                "$tuning/repairPriceShare",
                "blueprint/protest-day/shiftLengthSeconds",
                "blueprint/protest-day/qualityThresholdPercent"
            )
        )
    }

    @Test
    fun `a scenario changes every number of the update`() {
        val level = "levels/system-update"
        assertTunable(
            whole = listOf(
                "$level/startingCash",
                "$level/starThresholds/oneStar",
                "$level/waves/first-update/content/groupCount"
            ),
            fractions = listOf(
                "$level/waves/first-update/startSeconds",
                "$level/waves/first-update/warningSeconds",
                "$level/waves/first-update/content/secondsPerGroup",
                "blueprint/system-update/floorTuning/conveyorSpeedTilesPerSecond",
                "blueprint/system-update/shiftLengthSeconds",
                "blueprint/system-update/qualityThresholdPercent"
            )
        )
    }

    @Test
    fun `an update without groups or time is warned about`() {
        for (name in listOf("groupCount", "secondsPerGroup")) {
            val path = "levels/system-update/waves/first-update/content/$name"
            val patch = PatchOperation(PatchOp.SET, path, JsonPrimitive(0))
            val warnings = OverlayApplier.apply(content, listOf(patch)).warnings
            assertTrue(name in warnings.single(), "$warnings")
        }
    }

    private fun assertTunable(whole: List<String>, fractions: List<String>) {
        val values = whole.associateWith { JsonPrimitive(4) } + fractions.associateWith { JsonPrimitive(0.75f) }
        for ((path, value) in values) {
            val tuned = OverlayApplier.apply(content, listOf(PatchOperation(PatchOp.SET, path, value))).content
            assertNotEquals(content, tuned, path)
        }
    }
}
