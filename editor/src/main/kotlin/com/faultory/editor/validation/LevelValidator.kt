package com.faultory.editor.validation

import com.faultory.core.content.LevelContentCheck
import com.faultory.core.content.LevelDefinition
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import java.nio.file.Files

object LevelValidator : Validator<AssetSelection.Level> {
    override fun validate(
        selection: AssetSelection.Level,
        context: ValidationContext,
    ): List<ValidationIssue> {
        val repository = context.repository
        val level = repository.levelCatalog.levels.firstOrNull { it.id == selection.id }
            ?: return emptyList()

        val issues = mutableListOf<ValidationIssue>()

        if (level.id.isBlank()) {
            issues += ValidationIssue(Severity.ERROR, "Level id must not be blank", fieldName = "id")
        }

        if (level.id.isNotBlank() &&
            repository.levelCatalog.levels.count { it.id == level.id } > 1
        ) {
            issues += ValidationIssue(
                Severity.ERROR,
                "Duplicate level id '${level.id}'",
                fieldName = "id",
            )
        }

        issues += referenceIssues(level, repository)

        val shopPath = repository.rootPath.resolve(level.shopAssetPath)
        if (!Files.isRegularFile(shopPath)) {
            issues += ValidationIssue(
                Severity.ERROR,
                "shopAssetPath '${level.shopAssetPath}' does not resolve to a file",
                fieldName = "shopAssetPath",
            )
        }

        return issues
    }

    /** Every id the level names must resolve, and what it offers must work there. */
    private fun referenceIssues(level: LevelDefinition, repository: AssetRepository): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()

        val workerIds = repository.shopCatalog.workers.map { it.id }.toSet()
        level.availableWorkerIds.forEachIndexed { index, id ->
            if (id !in workerIds) {
                issues += ValidationIssue(
                    Severity.ERROR,
                    "availableWorkerIds[$index] '$id' does not resolve to a worker",
                    fieldName = "availableWorkerIds[$index]",
                )
            }
        }

        val machineIds = repository.shopCatalog.machines.map { it.id }.toSet()
        level.availableMachineIds.forEachIndexed { index, id ->
            if (id !in machineIds) {
                issues += ValidationIssue(
                    Severity.ERROR,
                    "availableMachineIds[$index] '$id' does not resolve to a machine",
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

        val productIds = repository.shopCatalog.products.map { it.id }.toSet()
        level.targetProductIds.forEachIndexed { index, id ->
            if (id !in productIds) {
                issues += ValidationIssue(
                    Severity.ERROR,
                    "targetProductIds[$index] '$id' does not resolve to a product",
                    fieldName = "targetProductIds[$index]",
                )
            }
        }

        issues += conditionIssues(level.unlockCondition, "unlockCondition", repository)
        issues += conditionIssues(level.cleanerSpawnCondition, "cleanerSpawnCondition", repository)
        issues += contentIssues(level, repository, knownIds = workerIds + machineIds + productIds)

        return issues
    }

    private fun contentIssues(
        level: LevelDefinition,
        repository: AssetRepository,
        knownIds: Set<String>,
    ): List<ValidationIssue> =
        LevelContentCheck.problems(level, repository.levelCatalog.levels, repository.shopCatalog)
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
