package com.faultory.balance

import com.faultory.core.content.GameContent
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelWave
import com.faultory.core.content.WaveContent
import com.faultory.core.content.WorkerRoleProfile
import com.faultory.core.content.numbersNotPositive
import com.faultory.core.content.sharesOutOfRange

object RangeValidator {
    fun validate(content: GameContent): List<String> {
        val warnings = mutableListOf<String>()
        validateWorkers(content, warnings)
        validateMachines(content, warnings)
        validateCostumes(content, warnings)
        validateLevels(content, warnings)
        validateVisitors(content, warnings)
        validateBlueprints(content, warnings)
        return warnings
    }

    private fun validateWorkers(content: GameContent, warnings: MutableList<String>) {
        for (worker in content.shopCatalog.workers) {
            val wPath = "catalog/workers/${worker.id}"
            if (worker.hireCost < 0) warnings += "$wPath/hireCost=${worker.hireCost} must be non-negative"
            if (worker.walkSpeed <= 0f) warnings += "$wPath/walkSpeed=${worker.walkSpeed} must be positive"
            for (rp in worker.roleProfiles) {
                validateRoleProfile(rp, "$wPath/roleProfiles/${rp.role}", warnings)
            }
        }
    }

    private fun validateRoleProfile(rp: WorkerRoleProfile, rpPath: String, warnings: MutableList<String>) {
        rp.defectChance?.let {
            if (it !in 0f..1f) warnings += "$rpPath/defectChance=$it outside [0,1]"
        }
        rp.detectionAccuracy?.let {
            if (it !in 0f..1f) warnings += "$rpPath/detectionAccuracy=$it outside [0,1]"
        }
        if (rp.sabotageChance !in 0f..1f) {
            warnings += "$rpPath/sabotageChance=${rp.sabotageChance} outside [0,1]"
        }
        if (rp.falsePositiveChance !in 0f..1f) {
            warnings += "$rpPath/falsePositiveChance=${rp.falsePositiveChance} outside [0,1]"
        }
        rp.beltTripChance?.let {
            if (it !in 0f..1f) warnings += "$rpPath/beltTripChance=$it outside [0,1]"
        }
        rp.spawnChance?.let {
            if (it !in 0f..1f) warnings += "$rpPath/spawnChance=$it outside [0,1]"
        }
    }

    private fun validateMachines(content: GameContent, warnings: MutableList<String>) {
        for (machine in content.shopCatalog.machines) {
            val mPath = "catalog/machines/${machine.id}"
            if (machine.installCost < 0) {
                warnings += "$mPath/installCost=${machine.installCost} must be non-negative"
            }
            if (machine.operationDurationSeconds <= 0f) {
                warnings += "$mPath/operationDurationSeconds=${machine.operationDurationSeconds} must be positive"
            }
            machine.recipe?.let { recipe ->
                if (recipe.defectChance !in 0f..1f) {
                    warnings += "$mPath/recipe/defectChance=${recipe.defectChance} outside [0,1]"
                }
                if (recipe.durationSeconds <= 0f) {
                    warnings += "$mPath/recipe/durationSeconds=${recipe.durationSeconds} must be positive"
                }
            }
            machine.qaProfile?.let { qa ->
                if (qa.detectionAccuracy !in 0f..1f) {
                    warnings += "$mPath/qaProfile/detectionAccuracy=${qa.detectionAccuracy} outside [0,1]"
                }
                if (qa.falsePositiveChance !in 0f..1f) {
                    warnings += "$mPath/qaProfile/falsePositiveChance=${qa.falsePositiveChance} outside [0,1]"
                }
                if (qa.inspectionDurationSeconds <= 0f) {
                    warnings += "$mPath/qaProfile/inspectionDurationSeconds=${qa.inspectionDurationSeconds}" +
                        " must be positive"
                }
            }
            machine.fixtureProfile?.numbersNotPositive()?.forEach { (name, number) ->
                warnings += "$mPath/fixtureProfile/$name=$number must be positive"
            }
        }
    }

    private fun validateCostumes(content: GameContent, warnings: MutableList<String>) {
        for (costume in content.shopCatalog.costumes) {
            val cPath = "catalog/costumes/${costume.id}"
            if (costume.price < 0) warnings += "$cPath/price=${costume.price} must be non-negative"
            if (costume.speedFactor <= 0f || costume.speedFactor > 1f) {
                warnings += "$cPath/speedFactor=${costume.speedFactor} outside (0,1]"
            }
        }
    }

    private fun validateLevels(content: GameContent, warnings: MutableList<String>) {
        for (level in content.levelCatalog.levels) {
            val t = level.starThresholds
            if (t.oneStar > t.twoStar || t.twoStar > t.threeStar) {
                warnings += "levels/${level.id}/starThresholds must be non-decreasing " +
                    "(got ${t.oneStar},${t.twoStar},${t.threeStar})"
            }
            for (wave in level.waves) validateWave(content, level, wave, warnings)
        }
    }

    private fun validateWave(
        content: GameContent,
        level: LevelDefinition,
        wave: LevelWave,
        warnings: MutableList<String>
    ) {
        val wPath = "levels/${level.id}/waves/${wave.id}"
        val shiftLength = content.blueprintsByPath[level.shopAssetPath]?.shiftLengthSeconds ?: Float.MAX_VALUE
        if (wave.startSeconds !in 0f..shiftLength) {
            warnings += "$wPath/startSeconds=${wave.startSeconds} outside the shift"
        }
        if (wave.warningSeconds < 0f) {
            warnings += "$wPath/warningSeconds=${wave.warningSeconds} must be non-negative"
        }
        when (val waveContent = wave.content) {
            is WaveContent.Visitors -> for (group in waveContent.groups) {
                if (group.count <= 0) warnings += "$wPath/content/groups count=${group.count} must be positive"
            }
            is WaveContent.MachineUpdate -> {
                if (waveContent.groupCount < 1) {
                    warnings += "$wPath/content/groupCount=${waveContent.groupCount} must be positive"
                }
                if (!(waveContent.secondsPerGroup > 0f)) {
                    warnings += "$wPath/content/secondsPerGroup=${waveContent.secondsPerGroup} must be positive"
                }
            }
        }
    }

    private fun validateVisitors(content: GameContent, warnings: MutableList<String>) {
        for (visitor in content.visitorCatalog.visitors) {
            val vPath = "visitors/${visitor.id}"
            if (visitor.visitSeconds <= 0f) {
                warnings += "$vPath/visitSeconds=${visitor.visitSeconds} must be positive"
            }
            visitor.behaviour.numbersNotPositive().forEach { (name, number) ->
                warnings += "$vPath/behaviour/$name=$number must be positive"
            }
            visitor.behaviour.sharesOutOfRange().forEach { (name, share) ->
                warnings += "$vPath/behaviour/$name=$share outside [0,1]"
            }
        }
    }

    private fun validateBlueprints(content: GameContent, warnings: MutableList<String>) {
        for ((_, blueprint) in content.blueprintsByPath) {
            val bPath = "blueprint/${blueprint.id}"
            if (blueprint.shiftLengthSeconds <= 0f) {
                warnings += "$bPath/shiftLengthSeconds=${blueprint.shiftLengthSeconds} must be positive"
            }
            if (blueprint.qualityThresholdPercent !in 0f..100f) {
                warnings += "$bPath/qualityThresholdPercent=${blueprint.qualityThresholdPercent} outside [0,100]"
            }
            val ft = blueprint.floorTuning
            if (ft.shiftRefundShare !in 0f..1f) {
                warnings += "$bPath/floorTuning/shiftRefundShare outside [0,1]"
            }
            if (ft.repairPriceShare !in 0f..1f) {
                warnings += "$bPath/floorTuning/repairPriceShare outside [0,1]"
            }
            if (!(ft.repairSeconds > 0f)) {
                warnings += "$bPath/floorTuning/repairSeconds must be positive"
            }
            if (ft.beltCarryChance !in 0f..1f) {
                warnings += "$bPath/floorTuning/beltCarryChance outside [0,1]"
            }
            if (!(ft.machinePassFactor > 0f)) {
                warnings += "$bPath/floorTuning/machinePassFactor must be positive"
            }
            if (ft.machinePassJitterShare !in 0f..1f) {
                warnings += "$bPath/floorTuning/machinePassJitterShare outside [0,1]"
            }
            if (ft.conveyorSpeedTilesPerSecond <= 0f) {
                warnings += "$bPath/floorTuning/conveyorSpeedTilesPerSecond must be positive"
            }
            if (ft.wetTileSlipBaseChance !in 0f..1f) {
                warnings += "$bPath/floorTuning/wetTileSlipBaseChance outside [0,1]"
            }
            if (ft.wetTileSlipJitterChance !in 0f..1f) {
                warnings += "$bPath/floorTuning/wetTileSlipJitterChance outside [0,1]"
            }
        }
    }
}
