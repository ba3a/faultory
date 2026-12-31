package com.faultory.editor.validation

import com.faultory.core.content.LevelContentCheck
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.MachineType
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.ui.tree.AssetSelection

object LevelValidator : Validator<AssetSelection.Level> {
    override fun validate(
        selection: AssetSelection.Level,
        context: ValidationContext,
    ): List<ValidationIssue> {
        val document = context.document
        val level = document.levelCatalog.levels.firstOrNull { it.id == selection.id }
            ?: return emptyList()

        val issues = mutableListOf<ValidationIssue>()

        if (level.id.isBlank()) {
            issues += ValidationIssue(Severity.ERROR, "Level id must not be blank", fieldName = "id")
        }

        if (level.id.isNotBlank() &&
            document.levelCatalog.levels.count { it.id == level.id } > 1
        ) {
            issues += ValidationIssue(
                Severity.ERROR,
                "Duplicate level id '${level.id}'",
                fieldName = "id",
            )
        }

        issues += referenceIssues(level, document)

        if (level.shopAssetPath !in document.blueprints) {
            issues += ValidationIssue(
                Severity.ERROR,
                "shopAssetPath '${level.shopAssetPath}' does not name a blueprint",
                fieldName = "shopAssetPath",
            )
        }

        issues += WaveIssues.of(level, document)
        issues += FactoryMapIssues.about(selection, document)

        return issues
    }

    /** Every id the level names must resolve, and what it offers must work there. */
    private fun referenceIssues(level: LevelDefinition, document: EditorDocument): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()

        val workerIds = document.shopCatalog.workers.map { it.id }.toSet()
        level.availableWorkerIds.forEachIndexed { index, id ->
            if (id !in workerIds) {
                issues += ValidationIssue(
                    Severity.ERROR,
                    "availableWorkerIds[$index] '$id' does not resolve to a worker",
                    fieldName = "availableWorkerIds[$index]",
                )
            }
        }

        val machineIds = document.shopCatalog.machines.map { it.id }.toSet()
        val counterItemIds = document.shopCatalog.machines.filter { it.type == MachineType.FIXTURE }.map { it.id }
        level.availableMachineIds.forEachIndexed { index, id ->
            if (id !in machineIds) {
                issues += ValidationIssue(
                    Severity.ERROR,
                    "availableMachineIds[$index] '$id' does not resolve to a machine",
                    fieldName = "availableMachineIds[$index]",
                )
            }
            if (id in counterItemIds) {
                issues += ValidationIssue(
                    Severity.ERROR,
                    "availableMachineIds[$index] '$id' is a FIXTURE, which every level sells without listing it",
                    fieldName = "availableMachineIds[$index]",
                )
            }
        }

        level.availableUpgradeIds.forEachIndexed { index, id ->
            if (id !in workerIds && id !in machineIds) {
                issues += ValidationIssue(
                    Severity.ERROR,
                    "availableUpgradeIds[$index] '$id' does not resolve to a worker or a machine",
                    fieldName = "availableUpgradeIds[$index]",
                )
            }
        }

        val productIds = document.shopCatalog.products.map { it.id }.toSet()
        level.targetProductIds.forEachIndexed { index, id ->
            if (id !in productIds) {
                issues += ValidationIssue(
                    Severity.ERROR,
                    "targetProductIds[$index] '$id' does not resolve to a product",
                    fieldName = "targetProductIds[$index]",
                )
            }
        }

        issues += levelIdIssues(level, document)
        issues += unlockConditionIssues(level.unlockCondition, "unlockCondition", document)
        issues += unlockConditionIssues(level.cleanerSpawnCondition, "cleanerSpawnCondition", document)
        issues += contentIssues(level, document, knownIds = workerIds + machineIds + productIds)

        return issues
    }

    private fun levelIdIssues(level: LevelDefinition, document: EditorDocument): List<ValidationIssue> {
        val levelIds = document.levelCatalog.levels.map { it.id }.toSet()
        val named = listOfNotNull(level.recommendedNextLevelId?.let { "recommendedNextLevelId" to it }) +
            level.supplyingLevelIds.mapIndexed { index, id -> "supplyingLevelIds[$index]" to id }
        return named.filter { it.second !in levelIds }.map { (field, id) ->
            ValidationIssue(Severity.ERROR, "$field '$id' does not resolve to a level", fieldName = field)
        }
    }

    private fun contentIssues(
        level: LevelDefinition,
        document: EditorDocument,
        knownIds: Set<String>,
    ): List<ValidationIssue> =
        LevelContentCheck.problems(level, document.levelCatalog.levels, document.shopCatalog)
            // An unknown id is already reported as unresolved.
            .filter { it.itemId in knownIds }
            .map { problem ->
                ValidationIssue(Severity.ERROR, problem.message, fieldName = fieldOf(level, problem.itemId))
            }

    private fun fieldOf(level: LevelDefinition, itemId: String): String {
        val lists = listOf(
            "availableWorkerIds" to level.availableWorkerIds,
            "availableMachineIds" to level.availableMachineIds,
            "availableUpgradeIds" to level.availableUpgradeIds,
            "targetProductIds" to level.targetProductIds,
        )
        // Every item the check looks at is in one of these lists.
        val (name, ids) = lists.first { itemId in it.second }
        return "$name[${ids.indexOf(itemId)}]"
    }
}
