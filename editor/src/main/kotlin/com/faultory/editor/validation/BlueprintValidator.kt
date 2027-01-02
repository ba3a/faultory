package com.faultory.editor.validation

import com.faultory.core.screens.shopfloor.SHOP_PLAY_WINDOW
import com.faultory.core.screens.worldview.CameraBounds
import com.faultory.core.screens.worldview.CameraTuning
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.ShopGrid
import com.faultory.core.shop.TileRect
import com.faultory.editor.ui.tree.AssetSelection

object BlueprintValidator : Validator<AssetSelection.Blueprint> {
    override fun validate(
        selection: AssetSelection.Blueprint,
        context: ValidationContext,
    ): List<ValidationIssue> {
        val blueprint = context.document.blueprints[selection.shopAssetPath] ?: return emptyList()

        val issues = mutableListOf<ValidationIssue>()
        issues += tuningIssues(blueprint)
        issues += beltIssues(blueprint)
        issues += floorIssues(blueprint)
        if (!blueprint.floor.isEmpty) issues += DoorIssues.of(blueprint)
        issues += cameraIssues(blueprint)
        issues += SceneryIssues.of(blueprint, context.document)
        return issues
    }

    private fun tuningIssues(blueprint: ShopBlueprint): List<ValidationIssue> {
        val tuning = blueprint.floorTuning
        return listOfNotNull(
            shareIssue("Refund share", "shiftRefundShare", tuning.shiftRefundShare),
            shareIssue("Repair price share", "repairPriceShare", tuning.repairPriceShare),
            positiveIssue("Repair time", "repairSeconds", tuning.repairSeconds),
            shareIssue("Belt carry chance", "beltCarryChance", tuning.beltCarryChance),
            positiveIssue("Machine pass factor", "machinePassFactor", tuning.machinePassFactor),
            shareIssue("Machine pass jitter share", "machinePassJitterShare", tuning.machinePassJitterShare),
        )
    }

    private fun positiveIssue(name: String, field: String, number: Float): ValidationIssue? =
        if (number > 0f) null
        else ValidationIssue(
            Severity.ERROR,
            "$name must be more than 0 (got $number)",
            fieldName = "floorTuning.$field",
        )

    private fun shareIssue(name: String, field: String, share: Float): ValidationIssue? =
        if (share in 0f..1f) null
        else ValidationIssue(
            Severity.ERROR,
            "$name must be from 0 to 1 (got $share)",
            fieldName = "floorTuning.$field",
        )

    private fun beltIssues(blueprint: ShopBlueprint): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        val ids = mutableSetOf<String>()
        blueprint.conveyorBelts.forEachIndexed { beltIndex, belt ->
            if (!ids.add(belt.id)) {
                issues += ValidationIssue(
                    Severity.ERROR,
                    "Duplicate conveyor belt id '${belt.id}'",
                    fieldName = "conveyorBelts[$beltIndex].id",
                )
            }
            if (belt.checkpoints.size < 2) {
                issues += ValidationIssue(
                    Severity.ERROR,
                    "Conveyor belt '${belt.id}' must have at least two checkpoints",
                    fieldName = "conveyorBelts[$beltIndex].checkpoints",
                )
                return@forEachIndexed
            }
            belt.checkpoints.zipWithNext().forEachIndexed { segmentIndex, (a, b) ->
                if (a == b) {
                    val nextIndex = segmentIndex + 1
                    issues += ValidationIssue(
                        Severity.ERROR,
                        "Conveyor belt '${belt.id}' has a zero-length segment " +
                            "between checkpoints $segmentIndex and $nextIndex",
                        fieldName = "conveyorBelts[$beltIndex].checkpoints[$nextIndex]",
                    )
                }
            }
        }
        return issues
    }

    /** Every belt must lie on the floor: the floor is the only extent [ShopGrid] knows. */
    private fun floorIssues(blueprint: ShopBlueprint): List<ValidationIssue> {
        val floor = blueprint.floor
        if (floor.isEmpty) {
            return listOf(
                ValidationIssue(
                    Severity.ERROR,
                    "Floor must be at least one tile wide and tall (got ${floor.width}x${floor.height})",
                    fieldName = "floor",
                ),
            )
        }

        val issues = mutableListOf<ValidationIssue>()
        val grid = ShopGrid(blueprint)
        grid.orderedBeltPaths.forEachIndexed { beltIndex, path ->
            val outside = path.firstOrNull { !grid.isBuildable(it) } ?: return@forEachIndexed
            val beltId = blueprint.conveyorBelts[beltIndex].id
            issues += ValidationIssue(
                Severity.ERROR,
                "Conveyor belt '$beltId' leaves the floor at tile (${outside.x}, ${outside.y})",
                fieldName = "conveyorBelts[$beltIndex]",
            )
        }
        return issues
    }

    /**
     * floor ⊆ rest ⊆ limit, and the limit must hold the play window at every resting pose of every
     * zoom - otherwise the camera would show past it without any overscroll at all.
     */
    private fun cameraIssues(blueprint: ShopBlueprint): List<ValidationIssue> {
        val framing = blueprint.camera
        val issues = mutableListOf<ValidationIssue>()
        if (!framing.rest.encloses(blueprint.floor)) {
            issues += ValidationIssue(
                Severity.ERROR,
                "Camera rest ${describe(framing.rest)} must enclose the floor ${describe(blueprint.floor)}",
                fieldName = "camera.rest",
            )
        }
        if (!framing.limit.encloses(framing.rest)) {
            issues += ValidationIssue(
                Severity.ERROR,
                "Camera limit ${describe(framing.limit)} must enclose the rest ${describe(framing.rest)}",
                fieldName = "camera.limit",
            )
        }
        val required = CameraBounds.of(framing, SHOP_PLAY_WINDOW).requiredLimit(CameraTuning.ZOOM_LADDER)
        if (!framing.limit.encloses(required)) {
            issues += ValidationIssue(
                Severity.ERROR,
                "Camera limit ${describe(framing.limit)} must enclose ${describe(required)}, " +
                    "what the play window shows at rest at every zoom",
                fieldName = "camera.limit",
            )
        }
        return issues
    }

    private fun describe(rect: TileRect): String = "(x=${rect.x}, y=${rect.y}, ${rect.width}x${rect.height})"
}
